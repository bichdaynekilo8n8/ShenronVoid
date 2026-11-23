package com.bich.shenron.combat;

import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Bounded effects use the same FK grip, locked direction and sampled contact as damage/rendering. */
public final class ShenronSwordEffects {
    private static final DustParticleOptions SILVER=new DustParticleOptions(new Vector3f(.82F,.79F,.95F),1.5F);
    private ShenronSwordEffects() { }
    public static void charge(ServerLevel level,Vec3 anchor,Vec3 facing,double scale,int age,double floor,double multiplier) {
        var pose=ShenronSwordPose.sample(age,floor);
        Vec3 grip=ShenronSwordCastSupport.worldPoint(anchor,facing,scale,pose.grip());
        if(age%4==0) {
            level.sendParticles(age<64?ParticleTypes.LARGE_SMOKE:ParticleTypes.REVERSE_PORTAL,
                    grip.x,grip.y,grip.z,6,scale*.3,scale*.4,scale*.3,.025);
            level.sendParticles(ModParticles.SHENRON_SWORD_SPARK.get(),grip.x,grip.y,grip.z,3,
                    scale*.2,scale*.35,scale*.2,.015);
        }
        if(age==20||age==ShenronSwordRules.LOCK)level.playSound(null,BlockPos.containing(anchor),
                SoundEvents.BEACON_ACTIVATE,SoundSource.HOSTILE,1.6F,.55F);
        if(age==191)level.playSound(null,BlockPos.containing(anchor),SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.HOSTILE,2F,.55F);
        if(age<ShenronSwordRules.LOCK||age%4!=0)return;
        // Same ±18-degree danger sector at either scale; fixed packet count.
        double yaw=Math.atan2(facing.z,facing.x);
        for(int step=1;step<=24;step++)for(int side:new int[]{-1,1}) {
            double a=yaw+Math.toRadians(ShenronSwordRules.HALF_ANGLE*side);
            double distance=ShenronSwordRules.RANGE*multiplier*step/24;
            double x=anchor.x+Math.cos(a)*distance,z=anchor.z+Math.sin(a)*distance;
            double y=ShenronSwordCastSupport.surface(level,x,z,anchor.y+2,20);
            if(Double.isFinite(y))level.sendParticles(SILVER,x,y+.08,z,1,.08,.02,.08,0);
        }
    }
    public static void impact(ServerLevel level,Vec3 anchor,Vec3 facing,double scale,double multiplier,
                               ShenronSwordCastSupport.Contact contact) {
        Vec3 point=contact.point();
        boolean grounded=ShenronSwordCastSupport.hasGroundContact(level, contact);
        level.sendParticles(ModParticles.SHENRON_SWORD_IMPACT.get(),point.x,point.y+.08,point.z,
                grounded?5:1,Math.min(3,scale*.45),.12,Math.min(3,scale*.45),.02);
        if(grounded)level.sendParticles(ParticleTypes.EXPLOSION,point.x,point.y+.2,point.z,5,
                Math.min(5,scale*.6),.3,Math.min(5,scale*.6),0);
        // Ground wave fans out in the same forward sector, with no secondary damage entity.
        double yaw=Math.atan2(facing.z,facing.x);
        for(int step=1;step<=24;step++)for(int lane=-1;lane<=1;lane++) {
            double a=yaw+Math.toRadians(lane*ShenronSwordRules.HALF_ANGLE);
            double d=ShenronSwordRules.RANGE*multiplier*step/24;
            double x=anchor.x+Math.cos(a)*d,z=anchor.z+Math.sin(a)*d;
            double y=ShenronSwordCastSupport.surface(level,x,z,anchor.y+3,24);
            if(Double.isFinite(y))level.sendParticles(ParticleTypes.CLOUD,x,y+.15,z,2,.3,.15,.3,.06);
        }
        level.playSound(null,BlockPos.containing(point),SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.HOSTILE,multiplier>1?4F:2F,.5F);
    }
    public static void earthshatterImpact(ServerLevel level, Vec3 point, boolean grounded) {
        level.sendParticles(ModParticles.SHENRON_SWORD_IMPACT.get(), point.x, point.y + .1, point.z,
                grounded ? 2 : 1, .32, .12, .32, .015);
        if (!grounded) return;
        var floor = BlockPos.containing(point.add(0, -.05, 0));
        var state = level.getBlockState(floor);
        if (!state.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                point.x, point.y + .18, point.z, 24, .66, .24, .66, .14);
        level.sendParticles(ParticleTypes.POOF, point.x, point.y + .25, point.z, 16, .65, .22, .65, .08);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, point.x, point.y + .45, point.z, 10, .46, .32, .46, .13);
        level.playSound(null, floor, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2F, .5F);
    }
    public static void dissolve(ServerLevel level,Vec3 anchor,Vec3 facing,double scale,int age,double floor) {
        if(age%4!=0||age>ShenronSwordRules.FADE_END)return;
        Vec3 grip=ShenronSwordCastSupport.worldPoint(anchor,facing,scale,ShenronSwordPose.sample(age,floor).grip());
        level.sendParticles(ParticleTypes.LARGE_SMOKE,grip.x,grip.y,grip.z,5,scale*.3,scale*.3,scale*.3,.02);
    }
}
