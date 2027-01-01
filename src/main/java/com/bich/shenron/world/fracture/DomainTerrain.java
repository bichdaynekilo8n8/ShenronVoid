package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Arrays;
import java.util.UUID;

/** Removes temporary layers in legacy vaults. Also scopes authorized spell writes to their exact cell. */
final class DomainTerrain implements DomainLayout.Brush {
    private static final TicketType<UUID> TICKET = TicketType.create("sovereign_arena", UUID::compareTo, 100);
    private static final class Layer {
        int[] cells = new int[32];
        int size;
        void add(int cell) {
            if (size == cells.length) cells = Arrays.copyOf(cells, size * 2);
            cells[size++] = cell;
        }
    }
    private final DomainLayout layout;
    private final Layer[] layers = new Layer[281];
    private final ChunkPos center;
    private final int radius;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private int column, layer, index, readyChunk;
    private long ticket = -1;
    DomainTerrain(DomainLayout layout) {
        this.layout = layout;
        center = new ChunkPos(layout.x() >> 4, layout.z() >> 4);
        radius = (layout.radius() + 15) >> 4;
    }

    boolean prepare(ServerLevel level, UUID id, long now, int columns) {
        if (ticket < 0 || now - ticket >= 40) {
            level.getChunkSource().addRegionTicket(TICKET, center, radius + 2, id, true);
            ticket = now;
        }
        int diameter = layout.inner() * 2;
        int count = diameter * diameter;
        for (int i = 0; i < columns && column < count; i++, column++)
            layout.paint(column % diameter - layout.inner(), column / diameter - layout.inner(), this);
        int span = radius * 2;
        for (int checked = 0; readyChunk < span * span && checked < 12; checked++) {
            int x = center.x - radius + readyChunk % span, z = center.z - radius + readyChunk / span;
            if (level.getChunkSource().getChunkNow(x, z) == null || !level.areEntitiesLoaded(ChunkPos.asLong(x, z)))
                break;
            readyChunk++;
        }
        return column == count && readyChunk == span * span && level.isPositionEntityTicking(
                cursor.set(layout.x(), DomainLayout.FLOOR, layout.z()));
    }
    void release(ServerLevel level, UUID id) {
        if (ticket >= 0) level.getChunkSource().removeRegionTicket(TICKET, center, radius + 2, id, true);
        ticket = -1;
        readyChunk = 0;
    }
    @Override public void put(int beat, int x, int y, int z, DomainLayout.Tile tile) {
        if (layers[beat] == null) layers[beat] = new Layer();
        int cell = (x + 128) | (z + 128) << 8 | (y + 1) << 16;
        layers[beat].add(cell);
    }
    boolean clear(ServerLevel level, int budget) {
        while (layer < layers.length) {
            var batch = layers[layer];
            if (batch == null || index >= batch.size) {
                layer++;
                index = 0;
                continue;
            }
            if (budget-- <= 0) return false;
            int cell = batch.cells[index++];
            int y = (cell >>> 16 & 255) - 1;
            cursor.set(layout.x() + (cell & 255) - 128, DomainLayout.FLOOR + y, layout.z() + (cell >>> 8 & 255) - 128);
            BlockState next = y >= 0 ? Blocks.AIR.defaultBlockState()
                    : (layout.ruin() ? DomainBlocks.WALL : DomainBlocks.SHELL).get().defaultBlockState();
            if (level.getBlockState(cursor) == next) continue;
            write(level, cursor, next);
        }
        return layer == layers.length;
    }

    // Only the exact write in progress may bypass the vault perimeter check.
    private static final ThreadLocal<BlockPos> WRITING = new ThreadLocal<>();
    static boolean writing(BlockPos pos) { return pos.equals(WRITING.get()); }

    static boolean write(ServerLevel level, BlockPos at, BlockState state) {
        if (!level.getServer().isSameThread() || !ChunkAvailability.hasChunk(level, at)) return false;
        if (!RelicEnergy.isolated(level.dimension())) {
            var d=DomainBoundary.at(level,at);
            if (d==null || !d.sealed() || !d.fits(new net.minecraft.world.phys.AABB(at))) return false;
        }
        var previous = WRITING.get();
        WRITING.set(at);
        try {
            return level.setBlock(at, state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS | 16 | 32);
        } finally {
            if (previous == null) WRITING.remove(); else WRITING.set(previous);
        }
    }
}
