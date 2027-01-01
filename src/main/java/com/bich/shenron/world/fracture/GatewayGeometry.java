package com.bich.shenron.world.fracture;

import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class GatewayGeometry {
    public static final double HEIGHT = 11.0;
    public static final double HALF_WIDTH = 3.40;
    public static final int PILLAR_HEIGHT = 74;
    public static final int APERTURE_SEGMENTS = 32;
    public static final int POINTS = 3;
    private static final int[] STEPS = {0, 1, -1, 2, -2};
    private static final int[] LEGACY_HEIGHTS = {0, -1, -2, -3, 1, 2};

    private GatewayGeometry() { }

    public static double width(double y) {
        double t = Math.clamp(y / HEIGHT, 0, 1);
        return .31 + 2.66 * Math.pow(Math.sin(Math.PI * t), .78) + .15 * Math.sin(Math.TAU * t * 3);
    }

    public static double drift(double y) {
        double t = Math.clamp(y / HEIGHT, 0, 1);
        return .29 * Math.sin(Math.TAU * t) + .34 * Math.sin(Math.PI * t * 3);
    }

    record Site(BlockPos base, Direction facing, boolean legacy) { }

    static double height(Site site) { return site.legacy ? 2.65 : HEIGHT; }

    static double halfWidth(Site site) { return HALF_WIDTH * (site.legacy ? .295 : 1); }

    static boolean crosses(Site site, Vec3 previous, Vec3 current, double bodyHeight) {
        var center = Vec3.atBottomCenterOf(site.base());
        var normal = Vec3.atLowerCornerOf(site.facing().getNormal());
        double before = previous.subtract(center).dot(normal);
        double after = current.subtract(center).dot(normal);
        if (before == 0 || before * after > 0 || before == after) return false;
        var hit = previous.lerp(current, before / (before - after)).subtract(center);
        double y = hit.y + Math.min(1, bodyHeight * .55);
        if (y < .05 || y > height(site)) return false;
        double lateral = -hit.dot(Vec3.atLowerCornerOf(site.facing().getClockWise().getNormal()));
        return site.legacy() ? Math.abs(lateral) <= .89 : Math.abs(lateral - drift(y)) <= width(y) + .12;
    }

    static Site inFront(ServerLevel level, BlockPos origin, Direction forward) {
        Site fallback = null;
        for (int distance : new int[]{6, 8, 5, 10, 4, 12}) for (int offset : STEPS) {
            var column = origin.relative(forward, distance).relative(forward.getClockWise(), offset);
            if (!loaded(level, column) || !level.getWorldBorder().isWithinBounds(column)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
            if (y > origin.getY() + 4 || y < origin.getY() - 16) continue;
            var site = new Site(new BlockPos(column.getX(), y, column.getZ()), forward.getOpposite(), false);
            if (portalApproach(level, site)) return site;
            if (fallback == null && fits(level, site)) fallback = site;
        }
        return fallback;
    }

    static boolean portalApproach(ServerLevel level, Site site) {
        if (!loadedForRitual(level, site, List.of()) || !fits(level, site)) return false;
        var tangent = site.facing.getClockWise();
        int radius = site.legacy ? 1 : 2;
        for (int x = -radius; x <= radius; x++) for (int z = -1; z <= 1; z++) {
            var foot = site.base.relative(tangent, x).relative(site.facing, z);
            if (!loaded(level, foot) || !UnknownRealm.safe(level, Vec3.atBottomCenterOf(foot))) return false;
        }
        return true;
    }

    static boolean fits(ServerLevel level, Site site) {
        return site.legacy ? legacyFits(level, site) : aperture(level, site) && landing(level, site) != null;
    }

    static boolean aperture(ServerLevel level, Site site) {
        var base = site.base;
        if (base.getY() < level.getMinBuildHeight() + 2 || base.getY() + HEIGHT + 1 >= level.getMaxBuildHeight()) return false;
        var tangent = site.facing.getClockWise();
        for (int x = -3; x <= 3; x++) for (int z = -1; z <= 1; z++) {
            var foot = base.relative(tangent, x).relative(site.facing, z);
            if (!loaded(level, foot) || !level.getWorldBorder().isWithinBounds(foot)) return false;
            for (int y = 0; y <= HEIGHT; y++) {
                if (Math.abs(x) > width(y + .5) + Math.abs(drift(y + .5)) + .45) continue;
                var state = level.getBlockState(foot.above(y));
                if (!state.isAir()) return false;
            }
        }
        return UnknownRealm.safe(level, Vec3.atBottomCenterOf(base)) && openSky(level, base);
    }

    static List<BlockPos> pads(ServerLevel level, Site site) {
        if (site.base.getY() + PILLAR_HEIGHT + 5 >= level.getMaxBuildHeight()) return List.of();
        var result = new ArrayList<BlockPos>(POINTS);
        var base = site.base;
        double forward = Math.toRadians(site.facing.toYRot());
        for (int i = 0; i < POINTS; i++) {
            double a = forward + 1.57 + (i + .5) * Math.TAU / POINTS;
            int dx = (int) Math.round(Math.cos(a) * 12), dz = (int) Math.round(Math.sin(a) * 12);
            BlockPos found = null;
            search: for (int x : STEPS) for (int z : STEPS) {
                var column = base.offset(dx + x, 0, dz + z);
                if (!loaded(level, column) || !level.getWorldBorder().isWithinBounds(column)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
                if (Math.abs(y - base.getY()) > 9 || y + PILLAR_HEIGHT + 5 >= level.getMaxBuildHeight()) continue;
                var candidate = new BlockPos(column.getX(), y, column.getZ());
                if (padFits(level, candidate)) { found = candidate; break search; }
            }
            if (found == null) return List.of();
            result.add(found);
        }
        return List.copyOf(result);
    }

    static boolean padFits(ServerLevel level, BlockPos pad) {
        return loaded(level, pad) && level.getWorldBorder().isWithinBounds(pad) && openSky(level, pad)
                && UnknownRealm.safe(level, Vec3.atBottomCenterOf(pad));
    }

    static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private static boolean openSky(ServerLevel level, BlockPos pos) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY();
    }

    private static boolean legacyFits(ServerLevel level, Site site) {
        var width = site.facing.getClockWise();
        for (int x = -1; x <= 1; x++) {
            var foot = site.base.relative(width, x);
            if (!loaded(level, foot) || !UnknownRealm.safe(level, Vec3.atBottomCenterOf(foot))) return false;
            for (int y = 0; y < 3; y++) if (!level.getBlockState(foot.above(y)).isAir()) return false;
        }
        return landing(level, site) != null;
    }

    static Vec3 landing(ServerLevel level, Site site) {
        int maxStep = site.legacy ? 2 : 4;
        int minStep = site.legacy ? 1 : 2;
        for (Direction direction : new Direction[]{site.facing, site.facing.getOpposite()}) {
            for (int distance = maxStep; distance >= minStep; distance--) {
                for (int dy : site.legacy ? new int[]{0} : STEPS) {
                    var pos = site.base.relative(direction, distance).above(dy);
                    var point = Vec3.atBottomCenterOf(pos);
                    if (loaded(level, pos) && UnknownRealm.safe(level, point)
                            && (site.legacy || connected(level, site.base, direction, distance, dy))) return point;
                }
            }
        }
        return null;
    }

    private static boolean connected(ServerLevel level, BlockPos base, Direction side, int distance, int end) {
        int from = 0;
        for (int i = 1; i <= distance; i++) {
            var foot = base.relative(side, i);
            if (!loaded(level, foot)) return false;
            int selected = Integer.MAX_VALUE;
            for (int dy : STEPS) {
                if (Math.abs(dy - from) > 1 || i == distance && dy != end) continue;
                if (UnknownRealm.safe(level, Vec3.atBottomCenterOf(foot.above(dy)))) { selected = dy; break; }
            }
            if (selected == Integer.MAX_VALUE) return false;
            from = selected;
        }
        return true;
    }

    static boolean loadedForRitual(ServerLevel level, Site site, List<BlockPos> pads) {
        var tangent = site.facing.getClockWise();
        int radius = site.legacy ? 2 : 4;
        for (int x : new int[]{-radius, radius}) for (int z : new int[]{-radius, radius}) {
            if (!loaded(level, site.base.relative(tangent, x).relative(site.facing, z))) return false;
        }
        for (var pad : pads) if (!loaded(level, pad)) return false;
        return true;
    }

    static Site returnExit(ServerLevel level, BlockPos origin) {
        for (int distance = 4; distance <= 8; distance++) {
            for (var direction : new Direction[]{Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST}) {
                for (int dy : LEGACY_HEIGHTS) for (int lateral : STEPS) {
                    var base = origin.relative(direction, distance).relative(direction.getClockWise(), lateral).above(dy);
                    var site = new Site(base, direction, true);
                    if (fits(level, site)) {
                        var full = new Site(base, direction, false);
                        return fits(level, full) ? full : site;
                    }
                }
            }
        }
        return null;
    }
}
