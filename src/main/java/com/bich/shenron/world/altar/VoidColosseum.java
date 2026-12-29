package com.bich.shenron.world.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** Immutable, chunk-local Colosseum blueprints. Each saved layout selects its own asset. */
public final class VoidColosseum {
    public static final int V2 = 2, VERSION = 3;
    private static final int PACKED_MIN_Y = -5, PACKED_HEIGHT = 72;
    public static final BlockPos ARRIVAL = new BlockPos(0, 1, 8);

    private final Map<Long, int[]> chunks;
    private final BlockState[] palette;
    private final AABB bounds;
    private final List<CovenantPillars.Pillar> pillars;

    private VoidColosseum(Map<Long, int[]> chunks, BlockState[] palette, AABB bounds,
                          List<CovenantPillars.Pillar> pillars) {
        this.chunks = Map.copyOf(chunks);
        this.palette = palette;
        this.bounds = bounds;
        this.pillars = List.copyOf(pillars);
    }

    private static final class Expanded {
        static final VoidColosseum BLUEPRINT = load("void_colosseum_v3.nbt", true);
    }

    private static final class Original {
        static final VoidColosseum BLUEPRINT = load("void_colosseum.nbt", false);
    }

    public static VoidColosseum blueprint() { return Expanded.BLUEPRINT; }

    public static boolean isColosseum(int version) { return version == V2 || version == VERSION; }

    public static VoidColosseum forLayout(int version) {
        return switch (version) {
            case V2 -> Original.BLUEPRINT;
            case VERSION -> Expanded.BLUEPRINT;
            default -> null;
        };
    }

    public AABB bounds() { return bounds; }
    public Set<Long> occupiedChunks() { return chunks.keySet(); }
    List<CovenantPillars.Pillar> pillars() { return pillars; }

    public boolean affects(int cx, int cz) { return chunks.containsKey(ShatteredAltar.key(cx, cz)); }

    public static boolean core(BlockPos pos) {
        return pos.getY() == 0 && pos.getX() >= -1 && pos.getX() <= 0
                && pos.getZ() >= -1 && pos.getZ() <= 0;
    }

    public BlockState originalAt(BlockPos pos) {
        int[] blocks = chunks.get(ShatteredAltar.key(pos.getX() >> 4, pos.getZ() >> 4));
        if (blocks == null || pos.getY() < bounds.minY || pos.getY() >= bounds.maxY) return Blocks.AIR.defaultBlockState();
        int local = ((pos.getY() - PACKED_MIN_Y) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
        int index = Arrays.binarySearch(blocks, local << 8);
        if (index < 0) index = -index - 1;
        return index < blocks.length && blocks[index] >>> 8 == local
                ? palette[blocks[index] & 255] : Blocks.AIR.defaultBlockState();
    }

    public int emit(int cx, int cz, BiConsumer<BlockPos, BlockState> consumer) {
        int[] blocks = chunks.get(ShatteredAltar.key(cx, cz));
        if (blocks == null) return 0;
        for (int block : blocks) {
            int x = (cx << 4) + ((block >>> 8) & 15);
            int z = (cz << 4) + ((block >>> 12) & 15);
            consumer.accept(new BlockPos(x, PACKED_MIN_Y + (block >>> 16), z), palette[block & 255]);
        }
        return blocks.length;
    }

    void emitAll(BiConsumer<BlockPos, BlockState> consumer) {
        for (long key : chunks.keySet())
            emit(ChunkPos.getX(key), ChunkPos.getZ(key), consumer);
    }

    private static VoidColosseum load(String asset, boolean expanded) {
        try (var stream = VoidColosseum.class.getResourceAsStream("/data/shenronvoid/" + asset)) {
            if (stream == null) throw new IOException("Missing " + asset);
            var tag = NbtIo.readCompressed(stream, NbtAccounter.create((expanded ? 5 : 2) * 1024 * 1024));
            if (tag.getInt("DataVersion") != 3955) throw new IOException("Unexpected arena data version");
            var states = tag.getList("Palette", Tag.TAG_COMPOUND);
            if (states.isEmpty() || states.size() > 256) throw new IOException("Invalid arena palette size");
            BlockState[] palette = new BlockState[states.size()];
            for (int i = 0; i < palette.length; i++) {
                var state = states.getCompound(i);
                palette[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), state);
                var properties = state.getCompound("Properties");
                var actual = NbtUtils.writeBlockState(palette[i]);
                if (palette[i].isAir() || !actual.getString("Name").equals(state.getString("Name")))
                    throw new IOException("Invalid arena palette entry " + state);
                for (String name : properties.getAllKeys())
                    if (!properties.getString(name).equals(actual.getCompound("Properties").getString(name)))
                        throw new IOException("Invalid arena block property " + state);
            }
            Map<Long, int[]> chunks = new HashMap<>();
            var modules = tag.getList("Chunks", Tag.TAG_COMPOUND);
            if (modules.isEmpty()) throw new IOException("Empty arena asset");
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (int i = 0; i < modules.size(); i++) {
                var module = modules.getCompound(i);
                int cx = module.getInt("X"), cz = module.getInt("Z");
                int[] blocks = module.getIntArray("Blocks");
                if (blocks.length == 0 || chunks.putIfAbsent(ShatteredAltar.key(cx, cz), blocks) != null)
                    throw new IOException("Invalid arena chunk " + cx + ", " + cz);
                int previous = -1;
                for (int block : blocks) {
                    int local = block >>> 8;
                    if (local <= previous || (block >>> 16) >= PACKED_HEIGHT || (block & 255) >= palette.length)
                        throw new IOException("Invalid arena block in chunk " + cx + ", " + cz);
                    previous = local;
                    int x = (cx << 4) + ((block >>> 8) & 15);
                    int y = PACKED_MIN_Y + (block >>> 16);
                    int z = (cz << 4) + ((block >>> 12) & 15);
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    minZ = Math.min(minZ, z);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                    maxZ = Math.max(maxZ, z);
                }
            }
            var anchors = tag.getList("Pillars", Tag.TAG_COMPOUND);
            if (expanded && anchors.size() != 8) throw new IOException("Expanded arena requires eight pillars");
            var pillars = new ArrayList<CovenantPillars.Pillar>();
            for (int i = 0; i < anchors.size(); i++) {
                var anchor = anchors.getCompound(i);
                var crown = new BlockPos(anchor.getInt("X"), anchor.getInt("Y"), anchor.getInt("Z"));
                int shaftBase = anchor.getInt("ShaftBase");
                double radius = anchor.getDouble("ShaftRadius");
                if (shaftBase >= crown.getY() || !Double.isFinite(radius) || radius <= 0)
                    throw new IOException("Invalid pillar shaft at " + crown);
                pillars.add(new CovenantPillars.Pillar(crown, shaftBase, radius));
            }
            var bounds = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
            var blueprint = new VoidColosseum(chunks, palette, bounds, pillars);
            for (var pillar : pillars)
                if (!blueprint.originalAt(pillar.crown()).is(Blocks.SEA_LANTERN))
                    throw new IOException("Pillar crown is missing at " + pillar.crown());
            return blueprint;
        } catch (IOException exception) {
            throw new UncheckedIOException("Failed to load the Void Colosseum: " + asset, exception);
        }
    }
}
