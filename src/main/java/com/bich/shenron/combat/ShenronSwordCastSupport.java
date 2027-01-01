package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server geometry shared by the real sword and the 18.0 apparition. Never loads a chunk. */
public final class ShenronSwordCastSupport {
    public record Contact(double floorPixels,Vec3 point,boolean grounded) { }
    private ShenronSwordCastSupport() { }
    public static double surface(ServerLevel level,double x,double z,double ceiling,double depth) {
        int bx=net.minecraft.util.Mth.floor(x),bz=net.minecraft.util.Mth.floor(z);
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        int top=Math.min(level.getMaxBuildHeight()-1,net.minecraft.util.Mth.floor(ceiling));
        int bottom=Math.max(level.getMinBuildHeight(),net.minecraft.util.Mth.floor(ceiling-depth));
        for(int y=top;y>=bottom;y--) {
            pos.set(bx,y,bz);
            if(!ChunkAvailability.hasChunk(level, pos))return Double.NaN;
            var shape=level.getBlockState(pos).getCollisionShape(level,pos);
            // Test the actual x/z sample, not the maximum height of an entire stair block.
            double best=Double.NEGATIVE_INFINITY;
            for(AABB box:shape.toAabbs()) if(x-bx>=box.minX && x-bx<=box.maxX
                    && z-bz>=box.minZ && z-bz<=box.maxZ) best=Math.max(best,y+box.maxY);
            if(Double.isFinite(best)&&best<=ceiling+.001)return best;
        }
        return Double.NaN;
    }
    public static Vec3 groundedAnchor(ServerLevel level,Vec3 original) {
        double y=surface(level,original.x,original.z,original.y+.05,96);
        return Double.isFinite(y)?new Vec3(original.x,y,original.z):original;
    }
    public static Vec3 worldPoint(Vec3 anchor,Vec3 forward,double scale,ShenronSwordPose.Point local) {
        Vec3 side=new Vec3(-forward.z,0,forward.x);
        return anchor.add(side.scale(local.x()*scale/16)).add(forward.scale(-local.z()*scale/16))
                .add(0,local.y()*scale/16,0);
    }
    public static Contact contact(ServerLevel level,Vec3 anchor,Vec3 forward,double scale) {
        double floor=0;
        boolean grounded=false;
        Vec3 tip=anchor;
        for(int pass=0;pass<6;pass++) {
            tip=CastingSockets.sword(CastingSockets.Socket.WEAPON_EDGE, anchor, forward, scale,
                    ShenronSwordPose.sample(ShenronSwordRules.IMPACT, floor));
            double y=surface(level,tip.x,tip.z,anchor.y+1.5*scale,Math.max(32,12*scale));
            if(!Double.isFinite(y))return new Contact(floor,tip,false);
            double next=(y-anchor.y)*16/scale;
            // Do not invent a ground contact beyond the physical reach of the blade.
            if(Math.abs(next)>ShenronSwordRules.REACH_PIXELS*.85)return new Contact(floor,tip,false);
            grounded=true;
            if(Math.abs(next-floor)<.0001)break;
            floor=next;
        }
        tip=CastingSockets.sword(CastingSockets.Socket.WEAPON_EDGE, anchor, forward, scale,
                    ShenronSwordPose.sample(ShenronSwordRules.IMPACT, floor));
        double check=surface(level,tip.x,tip.z,tip.y+.1,1);
        grounded=grounded&&Double.isFinite(check)&&Math.abs(check-tip.y)<.04;
        return new Contact(floor,tip,grounded);
    }
    public static boolean hasGroundContact(ServerLevel level, Contact contact) {
        if (!contact.grounded()) return false;
        Vec3 point = contact.point();
        double floor = surface(level, point.x, point.z, point.y + .1, 1);
        return Double.isFinite(floor) && Math.abs(floor - point.y) < .04;
    }
    public static EarthshatterSource.GroundImpact resolveImpact(ServerLevel level, ShenronBossEntity owner,
            Vec3 anchor, Vec3 forward, double multiplier, Contact contact, EarthshatterWave.Profile profile) {
        impact(level, owner, anchor, forward, multiplier);
        boolean grounded = hasGroundContact(level, contact);
        ShenronSwordEffects.earthshatterImpact(level, contact.point(), grounded, profile);
        return grounded ? new EarthshatterSource.GroundImpact(contact.point(), level.getGameTime(),
                owner.getCombatPhase(), AltarEncounter.layout(owner)) : null;
    }
    /** One scan, one sector, one three-component transaction per victim. */
    public static void impact(ServerLevel level,ShenronBossEntity owner,Vec3 anchor,Vec3 forward,double multiplier) {
        AABB area=new AABB(anchor,anchor).inflate(ShenronSwordRules.RANGE*multiplier,
                ShenronSwordRules.HEIGHT*multiplier,ShenronSwordRules.RANGE*multiplier);
        for(LivingEntity victim:level.getEntitiesOfClass(LivingEntity.class,area,owner::isValidCombatTarget))
            if(ShenronSwordRules.inSector(victim.getX()-anchor.x,victim.getZ()-anchor.z,
                    victim.getBoundingBox().minY-anchor.y,victim.getBoundingBox().maxY-anchor.y,
                    forward.x,forward.z,multiplier)) ShenronCombatDamage.hitUncappedSword(owner,victim,multiplier);
    }
}
