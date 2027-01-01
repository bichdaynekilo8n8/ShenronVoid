package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Predicate;

/** One snapshot of the traversable, exposed floor around the blade's ground contact. */
public final class EarthshatterSurface {
    public static final double MIN_LIFT = .003;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private final Map<Long, Tile> tiles;

    private EarthshatterSurface(Map<Long, Tile> tiles) { this.tiles = Map.copyOf(tiles); }

    public Collection<Tile> tiles() { return tiles.values(); }

    public Tile tile(int x, int z) { return tiles.get(column(x, z)); }

    public record Tile(BlockPos pos, BlockState state, double distance, double variation, EarthshatterWave.Profile profile) {
        public boolean isPresent(Level level) {
            return ChunkAvailability.hasChunk(level, pos) && level.getBlockState(pos) == state && level.getBlockState(pos.above()).isAir();
        }

        public double lift(double age) {
            double height = EarthshatterWave.height(profile, age, distance, variation);
            return height >= MIN_LIFT ? height : 0;
        }

        public double heightAt(double lift, double tilt, double x, double z) {
            return lift > 0 ? Math.max(.002, lift + tilt * (x - z)) : 0;
        }

        public double top(double age, double x, double z) {
            double lift = lift(age);
            return pos.getY() + 1 + heightAt(lift, EarthshatterWave.tilt(age, lift, variation),
                    Mth.clamp(x - pos.getX(), 0, 1), Mth.clamp(z - pos.getZ(), 0, 1));
        }
    }

    public static EarthshatterSurface capture(Level level, Vec3 point, EarthshatterWave.Profile profile,
                                             Predicate<BlockPos> inside) {
        var tiles = new HashMap<Long, Tile>();
        var visited = new HashSet<Long>();
        var frontier = new ArrayDeque<BlockPos>();
        BlockPos seed = BlockPos.containing(point.add(0, -.05, 0));
        frontier.add(seed);
        for (Direction side : SIDES) frontier.addLast(seed.relative(side));
        while (!frontier.isEmpty()) {
            BlockPos search = frontier.removeFirst();
            long column = column(search.getX(), search.getZ());
            double distance = Math.hypot(search.getX() + .5 - point.x, search.getZ() + .5 - point.z);
            if (distance > profile.radius() || !ChunkAvailability.hasChunk(level, search) || tiles.containsKey(column)
                    || !visited.add(search.asLong())) continue;
            BlockPos pos = surface(level, search, seed.getY(), inside);
            if (pos == null) continue;
            // Keep the position-only variation stable when a block supplies its own model seed.
            @SuppressWarnings("deprecation")
            double variation = (Mth.getSeed(pos) & 255) / 255D;
            tiles.put(column, new Tile(pos, level.getBlockState(pos), distance, variation, profile));
            for (Direction side : SIDES) frontier.addLast(pos.relative(side));
        }
        return new EarthshatterSurface(tiles);
    }

    private static BlockPos surface(Level level, BlockPos around, int originY, Predicate<BlockPos> inside) {
        for (int step = 1; step >= -1; step--) {
            var pos = around.offset(0, step, 0);
            if (Math.abs(pos.getY() - originY) > 3 || level.isOutsideBuildHeight(pos) || !inside.test(pos.above())) continue;
            var state = level.getBlockState(pos);
            if (state.getRenderShape() == RenderShape.MODEL && state.isSolidRender(level, pos)
                    && state.isCollisionShapeFullBlock(level, pos) && !state.hasBlockEntity() && !state.isSignalSource()
                    && state.getFluidState().isEmpty() && state.getDestroySpeed(level, pos) >= 0
                    && level.getBlockState(pos.above()).isAir()) return pos;
        }
        return null;
    }

    private static long column(int x, int z) { return BlockPos.asLong(x, 0, z); }
}
