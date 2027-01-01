package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Narrow phase uses time of entry, not the empty corners of a swept bounding box. */
final class FlightEnvelope {
    private static final double EPS = 1e-7;
    private final EnderDragon dragon;
    private final ServerLevel level;
    private final DomainAwareness arena;
    private List<EndCrystal> crystals = List.of();
    private AABB scanned;
    private long scannedAt;
    String reason = "clear";
    boolean overlap;
    int blockedWing;
    Vec3 separation = Vec3.ZERO;

    FlightEnvelope(EnderDragon d, DomainAwareness arena) {
        dragon = d;
        level = (ServerLevel)d.level();
        this.arena = arena;
    }

    static boolean blocks(AABB box, Vec3 v, AABB block) {
        if (box.intersects(block)) {
            // Reject motion toward the obstacle centre, even on a fully contained axis.
            return deepens(box.minX, box.maxX, block.minX, block.maxX, v.x)
                    || deepens(box.minY, box.maxY, block.minY, block.maxY, v.y)
                    || deepens(box.minZ, box.maxZ, block.minZ, block.maxZ, v.z);
        }
        double enter = 0, leave = 1;
        for (int axis = 0; axis < 3; axis++) {
            double delta = axis == 0 ? v.x : axis == 1 ? v.y : v.z;
            double lo = axis == 0 ? block.minX-box.maxX : axis == 1 ? block.minY-box.maxY : block.minZ-box.maxZ;
            double hi = axis == 0 ? block.maxX-box.minX : axis == 1 ? block.maxY-box.minY : block.maxZ-box.minZ;
            if (Math.abs(delta) < EPS) {
                if (lo >= 0 || hi <= 0) return false;
            } else {
                enter = Math.max(enter, (delta > 0 ? lo : hi)/delta);
                leave = Math.min(leave, (delta > 0 ? hi : lo)/delta);
                if (enter >= leave) return false;
            }
        }
        return true;
    }

    private static boolean deepens(double low, double high, double a, double b, double v) {
        return v > EPS && low+high < a+b-EPS || v < -EPS && low+high > a+b+EPS;
    }

    boolean clear(Vec3 at, FlightPose pose) {
        return sweep(at, pose, at, pose, false);
    }

    // Sample ahead of each wrist independently. Steering cues alone never retract a wing.
    boolean tight(Vec3 at,FlightPose pose,Vec3 velocity,int side) {
        // Check the open wing even while folded, otherwise the signal oscillates at a wall.
        Vec3 ahead=MovementPredictor.limit(velocity.scale(14),23);
        var open=new FlightPose(pose.yaw(),pose.pitch(),pose.look(),pose.bank(),pose.trail());
        float arc=Mth.clamp(-pose.trail()*.96f,-38,38);
        var turn=new FlightPose(pose.yaw()+arc,pose.pitch(),pose.look(),pose.bank(),pose.trail());
        for(int i=2;i>=0;i--) {
            double reach=8.25+3*i;
            Vec3 p=at.add(open.wing(side,reach));
            Vec3 delta=at.add(ahead).add(turn.wing(side,reach)).subtract(p);
            if(!segment(new AABB(p,p).inflate(1.85,2+i*.76,1.95),delta,false)) return true;
        }
        return false;
    }

    // Three overlapping sweeps per semi-span. Near a wall, retract only the affected side.
    boolean spanClear(Vec3 at,FlightPose p,Vec3 end,FlightPose q) {
        return spanClear(at, p, end, q, false);
    }

    boolean spanClear(Vec3 at, FlightPose p, Vec3 end, FlightPose q, boolean escaping) {
        blockedWing=0;
        double bank = Math.abs(p.bank() - q.bank()), pitch = Math.abs(p.pitch() - q.pitch());
        double degrees = Math.abs(Mth.wrapDegrees(p.yaw() - q.yaw())) + Math.max(bank, pitch);
        int pieces = Math.max(1, (int)Math.ceil(degrees / 8));
        for(int side=-1;side<=1;side+=2) {
            for(int i=0;i<3;i++) {
                double reach=8.25+i*3;
                Vec3 start=at.add(p.wing(side,reach));
                for (int k = 1; k <= pieces; k++) {
                    float progress = (float)k / pieces;
                    Vec3 finish = at.lerp(end, progress).add(p.blend(q, progress).wing(side, reach));
                    if(!segment(new AABB(start,start).inflate(1.62,1.15,1.62),finish.subtract(start),escaping)) {
                        blockedWing=side;
                        return false;
                    }
                    start = finish;
                }
            }
        }
        return true;
    }

    boolean sweep(Vec3 from, FlightPose p, Vec3 to, FlightPose q, boolean escape) {
        reason = "clear";
        overlap = false;
        separation = Vec3.ZERO;
        double length = from.distanceTo(to);
        if (!Double.isFinite(length) || length > 64 || !arena.permits(from, to)) {
            reason = "domain";
            return false;
        }
        AABB region = new AABB(from, to).inflate(18);
        if (scanned == null || scannedAt != level.getGameTime()
                || !scanned.contains(region.minX,region.minY,region.minZ) || !scanned.contains(region.maxX,region.maxY,region.maxZ)) {
            scanned = region.inflate(20);
            scannedAt = level.getGameTime();
            crystals = level.getEntitiesOfClass(EndCrystal.class, scanned, EndCrystal::isAlive);
        }
        float turn = Math.abs(Mth.wrapDegrees(q.yaw()-p.yaw()));
        float arc=turn+Math.max(Math.abs(q.look()-p.look()),Math.max(Math.abs(q.bank()-p.bank()),
                Math.max(Math.abs(q.pitch()-p.pitch()),Math.abs(q.trail()-p.trail()))));
        int pieces = Math.max(1, (int)Math.ceil(Math.max(length/6,arc/6)));
        for (int i=0; i<dragon.getSubEntities().length; i++) {
            var part = dragon.getSubEntities()[i];
            Vec3 start = from.add(p.offset(i));
            var dimensions = part.getDimensions(part.getPose());
            for (int k=1; k<=pieces; k++) {
                float t = (float)k/pieces;
                Vec3 end = k == pieces ? to.add(q.offset(i)) : from.lerp(to,t).add(p.blend(q,t).offset(i));
                AABB box = dimensions.makeBoundingBox(start).deflate(EPS);
                if (!segment(box, end.subtract(start), escape)) return false;
                start = end;
            }
        }
        return true;
    }

    boolean segment(AABB box, Vec3 move, boolean escape) {
        AABB swept = box.expandTowards(move);
        var border = level.getWorldBorder();
        if (swept.minY < level.getMinBuildHeight() || swept.maxY > level.getMaxBuildHeight()
                || swept.minX < border.getMinX() || swept.maxX > border.getMaxX()
                || swept.minZ < border.getMinZ() || swept.maxZ > border.getMaxZ()
                || !ChunkAvailability.hasChunks(level, BlockPos.containing(swept.minX-1,swept.minY,swept.minZ-1),
                                      BlockPos.containing(swept.maxX+1,swept.maxY,swept.maxZ+1))) {
            reason = "bounds/unloaded";
            return false;
        }
        for (var c : crystals) {
            if (!c.isAlive() || !swept.intersects(c.getBoundingBox())) continue;
            if (obstacle(box, move, c.getBoundingBox(), escape)) {
                reason = "crystal";
                return false;
            }
        }
        // Skip empty chunk sections. Always consult live shapes for nonempty sections, including
        // tower shards, fences, scaffolding and changes made after the route was computed.
        if (empty(swept)) return true;
        for (var shape : level.getBlockCollisions(dragon, swept)) {
            for (var block : shape.toAabbs()) {
                if (obstacle(box, move, block, escape)) {
                    reason = "block";
                    return false;
                }
            }
        }
        return true;
    }

    private boolean obstacle(AABB box, Vec3 move, AABB obstacle, boolean escape) {
        if (box.intersects(obstacle)) {
            overlap = true;
            if (!escape) {
                double x = nearest(box.minX-obstacle.maxX,box.maxX-obstacle.minX);
                double y = nearest(box.minY-obstacle.maxY,box.maxY-obstacle.minY);
                double z = nearest(box.minZ-obstacle.maxZ,box.maxZ-obstacle.minZ);
                separation = Math.abs(x) <= Math.min(Math.abs(y),Math.abs(z)) ? new Vec3(-Math.signum(x),0,0)
                        : Math.abs(z) <= Math.abs(y) ? new Vec3(0,0,-Math.signum(z)) : new Vec3(0,-Math.signum(y),0);
                return true;
            }
        }
        return blocks(box,move,obstacle);
    }

    private static double nearest(double a, double b) {
        return Math.abs(a) <= Math.abs(b) ? a : b;
    }

    private boolean empty(AABB b) {
        int min = Math.max(0, level.getSectionIndex(Mth.floor(b.minY)-1));
        int max = Math.min(level.getSectionsCount()-1,level.getSectionIndex(Mth.floor(b.maxY)+1));
        for (int x=(Mth.floor(b.minX)-1)>>4; x<=(Mth.floor(b.maxX)+1)>>4; x++)
            for (int z=(Mth.floor(b.minZ)-1)>>4; z<=(Mth.floor(b.maxZ)+1)>>4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x,z);
                if (chunk == null) return false;
                for (int y=min; y<=max; y++) if (!chunk.getSection(y).hasOnlyAir()) return false;
            }
        return true;
    }
}
