package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Shared analytic hand/weapon chain; damage is a swept blade, not a sector-shaped AoE. */
public final class ShenronScythe {
    public static final int CHARGE=120, SWING_END=136, END=148;
    public static final double[][] BLADE={{0,26},{2,26.4},{4.5,25.2},{6.2,23},{7,20},{6.2,18.3},{5.5,20.5},{4.4,22},{2.7,23},{0,23.7}};
    private static final Map<ShenronBossEntity,State> STATES=new WeakHashMap<>();
    private static final class State {final Vec3 anchor;final Set<UUID> hit=new HashSet<>();int last=-1;State(Vec3 p){anchor=p;}}
    private ShenronScythe(){ }
    public static double poseTime(double age){return age<120?age*184/120:age<136?184+(age-120)*15/16:199+(Math.min(148,age)-136)*49/12;}
    public static double formation(double age){return ShenronSwordRules.between(age,0,32);}
    public static double opacity(double age){return 1-ShenronSwordRules.between(age,136,148);}
    public static double roll(double age){return Math.toRadians(38)*ShenronSwordRules.between(age,0,28);}
    public static ShenronSwordPose.Frame pose(double age){return ShenronSwordPose.sample(poseTime(age),-4);}
    public static Vec3 point(ShenronBossEntity boss,double age,double x,double y){
        var p=pose(age);double torso=p.pitch()[2]+p.pitch()[3];
        double pivotY=12+p.rootY()+p.pelvisY()+10*Math.cos(torso),pivotZ=10*Math.sin(torso);
        double scale=ShenronSwordRules.NATIVE_SCALE*boss.getScale(), pixels=16/scale;
        double px=p.grip().x()+x*pixels-6;
        double py=p.grip().y()-y*pixels*Math.cos(p.handAngle())-pivotY;
        double pz=p.grip().z()-y*pixels*Math.sin(p.handAngle())-pivotZ;
        // Undo the torso, apply the shoulder roll, then restore the torso's frame.
        double ly=py*Math.cos(torso)+pz*Math.sin(torso),lz=-py*Math.sin(torso)+pz*Math.cos(torso);
        double rx=px*Math.cos(roll(age))-ly*Math.sin(roll(age));
        double ry=px*Math.sin(roll(age))+ly*Math.cos(roll(age));
        Vec3 model=new Vec3(6+rx,pivotY+ry*Math.cos(torso)-lz*Math.sin(torso),pivotZ+ry*Math.sin(torso)+lz*Math.cos(torso));
        return boss.position().add(model.scale(scale/16).yRot((float)Math.toRadians(180-boss.getScytheYaw())));
    }
    public static void begin(ShenronBossEntity boss){
        boss.setScytheStart(boss.level().getGameTime());boss.setScytheYaw(boss.getYRot());STATES.put(boss,new State(boss.position()));
    }
    public static int tick(ShenronBossEntity boss,LivingEntity focus){
        int age=(int)boss.scytheAge(0);State state=STATES.get(boss);
        if(state==null||age<0)return 0;
        if(age<CHARGE){if(!boss.isFinalRage()){boss.setPos(state.anchor);boss.setDeltaMovement(Vec3.ZERO);}
            if(boss.isValidCombatTarget(focus))boss.setScytheYaw((float)Math.toDegrees(Math.atan2(-(focus.getX()-boss.getX()),focus.getZ()-boss.getZ())));}
        boss.setYRot(boss.getScytheYaw());boss.yBodyRot=boss.getScytheYaw();boss.yHeadRot=boss.getScytheYaw();
        if(state.last==age)return Math.max(0,END-age);
        ServerLevel level=(ServerLevel)boss.level();
        if(age<CHARGE&&age%8==0){Vec3 p=point(boss,age,formation(age),23*formation(age));
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,p.x,p.y,p.z,12,1,1,1,.04);}
        if(age==0)level.playSound(null,boss.blockPosition(),SoundEvents.BEACON_ACTIVATE,SoundSource.HOSTILE,1.5F,.6F);
        if(age>=CHARGE&&age<=SWING_END){
            if(state.last<CHARGE)level.playSound(null,boss.blockPosition(),SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.HOSTILE,2F,.5F);
            var victims=level.getEntitiesOfClass(LivingEntity.class,boss.getBoundingBox().inflate(31),v->boss.isValidCombatTarget(v)&&!v.isAlliedTo(boss)&&!state.hit.contains(v.getUUID()));
            for(double t=Math.max(CHARGE,state.last);t<=age+.001;t+=.2){
                for(int j=0;j<BLADE.length;j++){
                    var a=BLADE[j];var b=BLADE[(j+1)%BLADE.length];Vec3 from=point(boss,t,a[0],a[1]),to=point(boss,t,b[0],b[1]);
                    for(LivingEntity v:victims){
                        if(state.hit.contains(v.getUUID()))continue;
                        var box=v.getBoundingBox().inflate(.45);
                        double dx=Math.max(box.minX-boss.getX(),Math.max(0,boss.getX()-box.maxX));
                        double dy=Math.max(box.minY-boss.getY(),Math.max(0,boss.getY()-box.maxY));
                        double dz=Math.max(box.minZ-boss.getZ(),Math.max(0,boss.getZ()-box.maxZ));
                        if(dx*dx+dy*dy+dz*dz>900||(!box.contains(from)&&box.clip(from,to).isEmpty()))continue;
                        state.hit.add(v.getUUID());v.invulnerableTime=0;
                        v.hurt(boss.damageSources().source(ModDamageTypes.SHENRON_VOID,boss),100F+v.getMaxHealth()*.25F);
                    }
                }
            }
            Vec3 tip=point(boss,age,6,22);level.sendParticles(ParticleTypes.DRAGON_BREATH,tip.x,tip.y,tip.z,10,.4,.4,.4,.04);
        }
        if(age>=SWING_END&&state.last<SWING_END){Vec3 end=point(boss,SWING_END,4,23);
            Vec3 p=new Vec3(end.x,Math.max(end.y,boss.getY()+.12),end.z);
            level.sendParticles(new com.bich.shenron.particle.DarkMeteorOptions(com.bich.shenron.particle.DarkMeteorOptions.IMPACT,0,6),p.x,p.y,p.z,1,0,0,0,0);
            level.sendParticles(ParticleTypes.EXPLOSION,p.x,p.y,p.z,4,1,.3,1,0);
            level.playSound(null,p.x,p.y,p.z,SoundEvents.GENERIC_EXPLODE.value(),SoundSource.HOSTILE,1.3F,.65F);}
        state.last=age;return Math.max(0,END-age);
    }
    public static void stop(ShenronBossEntity boss){STATES.remove(boss);boss.setScytheStart(-1);}
}
