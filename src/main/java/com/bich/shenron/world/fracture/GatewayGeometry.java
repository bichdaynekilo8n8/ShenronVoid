package com.bich.shenron.world.fracture;

import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class GatewayGeometry {
    public static final int MIN_HEIGHT = 3;
    public static final int HEIGHT = 11;
    private static final int[] OFFSETS = {0, 1, -1, 2, -2};
    private static final int[] HEIGHT_OFFSETS = {0, -1, 1, -2, 2, -3, 3, -4};
    private static final int[] DISTANCES = {5, 4, 3, 6, 2, 8, 10};
    private static final Direction[] SIDES = {Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST};

    private GatewayGeometry() {}

    public static double width(double y) {
        double t = Math.clamp(y / HEIGHT, 0, 1);
        return .31 + 2.66 * Math.pow(Math.sin(Math.PI * t), .78) + .15 * Math.sin(Math.TAU * t * 3);
    }

    public static double drift(double y) {
        double t = Math.clamp(y / HEIGHT, 0, 1);
        return .29 * Math.sin(Math.TAU * t) + .34 * Math.sin(Math.PI * t * 3);
    }

    record Site(BlockPos base, Direction facing, int height) {
        Vec3 center() { return Vec3.atBottomCenterOf(base); }
        double scale() { return height / (double) HEIGHT; }
    }

    static boolean crosses(Site site, Vec3 previous, Vec3 current, double bodyHeight) {
        var center = site.center();
        var normal = Vec3.atLowerCornerOf(site.facing.getNormal());
        double before = previous.subtract(center).dot(normal), after = current.subtract(center).dot(normal);
        if (before == 0 || before * after > 0 || before == after) return false;
        var hit = previous.lerp(current, before / (before - after)).subtract(center);
        double y = hit.y + Math.min(1, bodyHeight * .55);
        if (y < .05 || y > site.height || hit.y < -.65 || hit.y + bodyHeight > site.height + .12) return false;
        double lateral = hit.dot(Vec3.atLowerCornerOf(site.facing.getCounterClockWise().getNormal()));
        return Math.abs(lateral - drift(y / site.scale()) * site.scale()) <= width(y / site.scale()) * site.scale();
    }

    static Site inFront(ServerLevel level, BlockPos origin, Direction forward) {
        return inFront(level,origin,forward,null);
    }

    static Site inFront(ServerLevel level, BlockPos origin, Direction forward, net.minecraft.world.entity.player.Player player) {
        for (int distance : DISTANCES) for (int offset : OFFSETS) {
            var column = origin.relative(forward,distance).relative(forward.getClockWise(),offset);
            for (int dy : HEIGHT_OFFSETS) {
                var foot = column.above(dy);
                if (!supported(level,foot)) continue;
                if (player != null && level.clip(new ClipContext(player.getEyePosition(),
                        Vec3.atBottomCenterOf(foot).add(0,1.1,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player))
                        .getType() != HitResult.Type.MISS) continue;
                var site = adapt(level,foot,forward.getOpposite());
                if (site != null) return site;
            }
        }
        return null;
    }

    static Site adapt(ServerLevel level, BlockPos base, Direction facing) {
        if (!supported(level, base)) return null;
        for (int size = HEIGHT; size >= MIN_HEIGHT; size--) {
            var site = new Site(base,facing,size);
            if (fits(level,site)) return site;
        }
        return null;
    }

    private static boolean supported(ServerLevel level,BlockPos foot) {
        return loaded(level,foot) && UnknownRealm.safeGatewayLanding(level,Vec3.atBottomCenterOf(foot));
    }

    static boolean fits(ServerLevel level, Site site) {
        if (!supported(level,site.base) || site.base.getY()+site.height > level.getMaxBuildHeight()
                || !loadedForRitual(level,site)) return false;
        var center = site.center();
        var side = Vec3.atLowerCornerOf(site.facing.getCounterClockWise().getNormal());
        // The same normalized profile is used by the OBJ rim and the crossing test.
        for (int i=0;i<site.height*2;i++) {
            double y = i*.5;
            double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
            for (int sample=0;sample<=2;sample++) {
                double h=(y+.25*sample)/site.scale();
                left=Math.min(left,(drift(h)-width(h))*site.scale());
                right=Math.max(right,(drift(h)+width(h))*site.scale());
            }
            var a=center.add(side.scale(left-.12)).add(0,y,0);
            var b=center.add(side.scale(right+.12)).add(0,y+.5,0);
            var slice=new AABB(a,b).inflate(.27* Math.abs(site.facing.getStepX()),0,.27*Math.abs(site.facing.getStepZ()));
            if (!level.getWorldBorder().isWithinBounds(slice) || level.getBlockCollisions(null,slice).iterator().hasNext()) return false;
        }
        return landing(level,site)!=null;
    }

    static Vec3 landing(ServerLevel level, Site site) {
        for (Direction direction : new Direction[]{site.facing,site.facing.getOpposite()}) {
            // Require at least one walkable or swimmable approach, also used as the return point.
            var nearest=site.base.relative(direction);
            for (int y : new int[]{0,1,-1}) {
                var first=nearest.above(y);
                if (!supported(level,first) || !clearStep(level,site.base,first)) continue;
                var second=first.relative(direction);
                if (supported(level,second) && clearStep(level,first,second)) return Vec3.atBottomCenterOf(second);
                return Vec3.atBottomCenterOf(first);
            }
        }
        return null;
    }

    private static boolean clearStep(ServerLevel level,BlockPos a,BlockPos b) {
        int top=Math.max(a.getY(),b.getY());
        var start=Vec3.atBottomCenterOf(a.atY(top));
        var end=Vec3.atBottomCenterOf(b.atY(top)).add(0,1.85,0);
        return !level.getBlockCollisions(null,new AABB(start,end).inflate(.31,0,.31)).iterator().hasNext();
    }

    static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    static boolean loadedForRitual(ServerLevel level, Site site) {
        var tangent=site.facing.getClockWise();
        int radius=(int)Math.ceil(3.5*site.scale());
        for (int x : new int[]{-radius,radius}) for (int z : new int[]{-2,2})
            if (!loaded(level,site.base.relative(tangent,x).relative(site.facing,z))) return false;
        return true;
    }

    static Site returnExit(ServerLevel level, BlockPos origin) {
        for (int distance=4;distance<=8;distance++) for (var direction:SIDES)
            for (int dy:HEIGHT_OFFSETS) for (int lateral:OFFSETS) {
                var site=adapt(level,origin.relative(direction,distance).relative(direction.getClockWise(),lateral).above(dy),direction);
                if (site!=null) return site;
            }
        return null;
    }
}
