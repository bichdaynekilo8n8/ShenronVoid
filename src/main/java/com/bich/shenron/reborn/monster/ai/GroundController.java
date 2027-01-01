package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

final class GroundController {
    private Vec3 waypoint;
    private long retry;
    private int trapped;

    static boolean supported(ServerLevel level, Vec3 at) {
        // The five-block torso needs continuous support. A roof is never a substitute for a floor.
        var pos = new BlockPos.MutableBlockPos();
        for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) {
            pos.set(at.x+x,at.y-.1,at.z+z);
            if (!ChunkAvailability.hasChunk(level, pos) || !level.getBlockState(pos).isFaceSturdy(level,pos,net.minecraft.core.Direction.UP))
                return false;
        }
        return true;
    }

    static Vec3 landing(ServerLevel level, Vec3 desired, double floor) {
        for (int i=0; i<9; i++) {
            Vec3 at = i == 0 ? desired : desired.add(3*Math.sin(i*Math.PI/4),0,3*Math.cos(i*Math.PI/4));
            BlockPos pos = BlockPos.containing(at);
            if (!ChunkAvailability.hasChunk(level, pos)) continue;
            int y = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos).getY();
            if (Math.abs(y-floor)>3 || y<=level.getMinBuildHeight()) continue;
            Vec3 site = new Vec3(at.x,y,at.z);
            if (supported(level,site)) return site;
        }
        return null;
    }

    boolean walk(EnderDragon d, ServerLevel level, FlightController flight, Perception.Contact c) {
        flight.mode = State.Flight.GROUND_COMBAT;
        Vec3 here = d.position();
        if (!supported(level,here) || c == null || !c.visible || c.distance > 48) {
            FlightController.stop(d);
            return false;
        }
        Vec3 delta = c.pos.subtract(here).multiply(1,0,1);
        if (delta.horizontalDistanceSqr() <= 49) {
            FlightController.stop(d);
            trapped = 0;
            waypoint = null;
            return true;
        }
        long now = level.getGameTime();
        if (now >= retry || waypoint != null && here.distanceToSqr(waypoint)<.16) {
            waypoint = null;
            retry = now+10;
            for (int i=0; i<7; i++) {
                float angle = (float)(((i+1)/2)*(i%2==1 ? 1 : -1)*Math.PI/6);
                Vec3 step = delta.normalize().yRot(angle);
                Vec3 point = here.add(step.scale(2));
                if (supported(level,here.add(step)) && supported(level,point)
                        && flight.path(d,step,point)) {
                    waypoint = point;
                    break;
                }
            }
        }
        if (waypoint != null && supported(level,here.lerp(waypoint,.15))
                && flight.scripted(d,waypoint,waypoint.subtract(here),.16,.06,5)) {
            trapped = 0;
            return true;
        }
        FlightController.stop(d);
        waypoint = null;
        return ++trapped < 12;
    }
}
