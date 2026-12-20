package com.bich.shenron.combat;

import com.bich.shenron.combat.LindverAerialAssaultPacket.Frame;
import com.bich.shenron.combat.LindverAerialAssaultPacket.Stage;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Skill 12: 800 world ticks, independent maneuver clock, locked dashes and straight energy balls. */
public final class LindverAerialAssaultSystem {
    public static final int SELECTION_WEIGHT = 234;
    public static final double FINISH_TICK = 800.0D;
    public static final double BLAST_RADIUS = 2.35D;
    private static final double ORB_SPEED = 1.42D;
    private static final Map<UUID,Flight> FLIGHTS = new HashMap<>();
    private LindverAerialAssaultSystem() {}
    private static final class Flight {
        final LindverEntity caster;
        final ServerLevel level;
        final long start;
        final UUID visualId = UUID.randomUUID();
        final ArrayList<Frame> cues = new ArrayList<>();
        int nextOrb;
        long lastTick=Long.MIN_VALUE, shotPoseUntil;
        int ticks, dashTicks, blockedTicks;
        double maneuverTime, nextAction=38.0D, phase;
        boolean scored, rageRewarded, landingAttempted, landedVisual;
        Vec3 dashDestination=Vec3.ZERO, velocity=Vec3.ZERO, landing;
        final ArrayList<Orb> orbs=new ArrayList<>();
        Flight(LindverEntity caster,ServerLevel level) { this.caster=caster;this.level=level;this.start=com.bich.shenron.temporal.TemporalEntityTime.time(caster); }
    }
    private static final class Orb {
        final int id;
        Vec3 pos; final Vec3 heading; int ticks;
        Orb(int id,Vec3 pos,Vec3 heading) { this.id=id;this.pos=pos;this.heading=heading; }
    }
    public static boolean isActive(LindverEntity caster) {
        if(caster==null)return false;
        Flight f=FLIGHTS.get(caster.getUUID());
        return f!=null&&f.caster==caster&&f.level==caster.level();
    }
    public static int selectionWeight(ServerLevel level,LindverEntity caster,LivingEntity target) {
        if(!LindverCombatController.canBeginLateSkill(level,caster,12))return 0;
        return !isActive(caster)&&LindverTacticalAI.isEnemy(level,caster,target)
                &&caster.distanceToSqr(target)<=36.0D*36.0D&&caster.hasLineOfSight(target)?SELECTION_WEIGHT:0;
    }
    public static boolean start(ServerLevel level,LindverEntity caster,LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level,caster,target)==0)return false;
        Flight f=new Flight(caster,level);f.phase=caster.getRandom().nextDouble()*Math.PI*2;
        FLIGHTS.put(caster.getUUID(),f);
        caster.getNavigation().stop();caster.setCombatAnimationActive(true);
        caster.setLateSkillPose(LindverLateSkillRules.AERIAL_ORBIT);
        caster.setOnGround(false);caster.setNoGravity(true);caster.setDeltaMovement(Vec3.ZERO);caster.fallDistance=0;
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null,caster.blockPosition(),SoundEvents.ENDER_DRAGON_FLAP,SoundSource.HOSTILE,1.5F,1.2F);
        return true;
    }
    public static void advance(ServerLevel level,LindverEntity caster,LivingEntity target) {
        Flight f=FLIGHTS.get(caster.getUUID());
        if(f==null||f.caster!=caster||f.level!=level)return;
        long now=com.bich.shenron.temporal.TemporalEntityTime.time(caster);
        if(!caster.isAlive()||caster.isRemoved()||ShenronStunHandler.isStunned(caster)
                ||!LindverTacticalAI.isEnemy(level,caster,target)||LindverLateSkillRules.aerialExpired(now,f.start)) {
            finish(caster);return;
        }
        if(f.lastTick!=Long.MIN_VALUE&&now<f.lastTick) { finish(caster);return; }
        if(!LindverLateSkillRules.newWorldTick(now,f.lastTick))return;
        f.lastTick=now;f.ticks=(int)(now-f.start);
        double acceleration=caster.getAccelerationMultiplier();
        f.maneuverTime+=acceleration;
        Vec3 center=target.getBoundingBox().getCenter();
        f.phase+=0.065D*acceleration;
        double radius=7.5D+Math.sin(f.ticks*0.04D)*2.1D;
        double vertical=4.2D+1.7D*Math.sin(f.ticks*0.075D);
        Vec3 goal=center.add(Math.cos(f.phase)*radius,vertical,Math.sin(f.phase)*radius);
        boolean landing=LindverLateSkillRules.landing(f.ticks);
        if(landing) {
            f.dashTicks=0;
            if(!f.landingAttempted) {
                f.landingAttempted=true;f.landing=findLanding(level,caster);
                if(f.landing==null&&LindverTacticalAI.blinkNear(level,caster,target,false))
                    f.landing=caster.position();
            }
            if(f.landing!=null)goal=f.landing;
            else goal=caster.position(); // End is still bounded at tick 800; never hover indefinitely.
        }
        boolean dashing=!landing&&f.dashTicks>0;
        if(dashing) { goal=f.dashDestination;f.dashTicks--; }
        if(landing&&f.landing!=null&&caster.position().distanceToSqr(f.landing)<0.04D)goal=caster.position();
        Vec3 from=caster.position(),towards=goal.subtract(from);
        double speed=(dashing?2.0D:0.67D)*acceleration;
        if(towards.lengthSqr()>0.0009D) {
            Vec3 wanted=towards.normalize().scale(Math.min(speed,towards.length()));
            f.velocity=dashing?wanted:f.velocity.lerp(wanted,landing?0.45D:0.28D);
            if(f.velocity.length()>towards.length())f.velocity=towards;
            if(LindverMidSkillSupport.move(level,caster,from.add(f.velocity)))f.blockedTicks=0;
            else {
                f.blockedTicks++;f.velocity=Vec3.ZERO;
                if(dashing)f.dashTicks=0;
                else if(!landing) {
                    // Try lateral/upward detours before resorting to a blink.
                    for(double side:new double[]{1,-1}) {
                        Vec3 evade=new Vec3(-wanted.z*side,0.35D,wanted.x*side);
                        if(LindverMidSkillSupport.move(level,caster,caster.position().add(evade)))break;
                    }
                }
            }
        } else { f.velocity=Vec3.ZERO;if(dashing)f.dashTicks=0; }
        boolean teleported=false;
        if(!landing&&f.blockedTicks>=8) {
            teleported=LindverTacticalAI.blinkNear(level,caster,target,false);
            f.blockedTicks=0;f.phase+=Math.PI*.5D;f.velocity=Vec3.ZERO;
        }
        Vec3 actual=caster.position().subtract(from);
        if(actual.lengthSqr()>0.0001D)LindverCombatController.recordNativeRelease(caster,12);
        if(!teleported&&actual.horizontalDistanceSqr()>0.0001D) {
            Vec3 facing = now < f.shotPoseUntil ? center.subtract(caster.position()) : actual;
            float wanted=(float)Math.toDegrees(Math.atan2(-facing.x,facing.z));
            float yaw=Mth.approachDegrees(caster.getYRot(),wanted,(float)Math.min(42,18*acceleration));
            caster.setYRot(yaw);caster.setYBodyRot(yaw);
        }
        double hx=target.getX()-caster.getX(),hz=target.getZ()-caster.getZ();
        float head=(float)Math.toDegrees(Math.atan2(-hx,hz));
        caster.setYHeadRot(caster.yBodyRot+Mth.clamp(Mth.wrapDegrees(head-caster.yBodyRot),-65,65));
        caster.setNoGravity(!(landing&&f.landing!=null&&caster.position().distanceToSqr(f.landing)<0.04D));
        if (landing && !caster.isNoGravity() && !f.landedVisual) {
            f.landedVisual = true;
            Vec3 feet = caster.position();
            f.cues.add(new Frame(0, Stage.LAND, feet, feet, new Vec3(0, 1, 0), 0, null));
        }
        if(!landing||caster.isNoGravity())caster.setOnGround(false);
        caster.setDeltaMovement(Vec3.ZERO);caster.fallDistance=0;caster.getNavigation().stop();
        caster.setLateSkillPose(landing?LindverLateSkillRules.AERIAL_LAND:dashing?LindverLateSkillRules.AERIAL_DASH:
                now<f.shotPoseUntil?LindverLateSkillRules.AERIAL_SHOT:LindverLateSkillRules.AERIAL_ORBIT);
        if(dashing&&!teleported&&!f.scored) {
            AABB collider=target.getBoundingBox().inflate(1.0D);
            if((collider.contains(from)||collider.clip(from,caster.position()).isPresent())
                    &&clearRay(level,caster,from.add(0,1,0),target.getBoundingBox().getCenter())) {
                f.scored=true;f.dashTicks=0;
                float damage=(float)Math.min(Float.MAX_VALUE,24.0D+target.getMaxHealth()*0.06D);
                if(LindverCombatController.dealAttributedPhysicalDamage(caster,target,damage)) {
                    reward(caster,f);
                    f.cues.add(new Frame(-f.ticks - 1, Stage.DASH_HIT, from, center, actual.normalize(), 0, null));
                }
            }
        }
        if(!landing&&f.dashTicks==0&&f.maneuverTime>=f.nextAction) {
            f.maneuverTime=0;f.nextAction=24.0D+caster.getRandom().nextInt(22);f.scored=false;
            if(caster.getRandom().nextBoolean()) {
                f.dashDestination=center;f.dashTicks=12;f.velocity=Vec3.ZERO;
                caster.setLateSkillPose(LindverLateSkillRules.AERIAL_DASH);
                level.playSound(null,caster.blockPosition(),SoundEvents.TRIDENT_RIPTIDE_2.value(),SoundSource.HOSTILE,1.3F,1.25F);
            } else if(f.orbs.size()<8) {
                Vec3 bearing = center.subtract(caster.position());
                float shotYaw = (float) Math.toDegrees(Math.atan2(-bearing.x, bearing.z));
                float yaw = Mth.approachDegrees(caster.getYRot(), shotYaw, (float) Math.min(42, 18 * acceleration));
                float pitch = caster.getSecondaryMotion().bodyPitch(1);
                float roll = caster.getSecondaryMotion().bodyRoll(1);
                Vec3 origin = CastingSockets.lindver(caster, "aerial_shot", 0, CastingSockets.Socket.PALM_R,
                        yaw, pitch, roll, 0).point();
                Vec3 chest = CastingSockets.lindver(caster, "aerial_shot", 0, CastingSockets.Socket.CHEST,
                        yaw, pitch, roll, 0).point();
                Vec3 aim = center.subtract(origin);
                if (aim.lengthSqr() > 1e-6D && clearRay(level, caster, chest, origin)) {
                    caster.setYRot(yaw);caster.setYBodyRot(yaw);caster.setYHeadRot(yaw);
                    caster.setLateSkillPose(LindverLateSkillRules.AERIAL_SHOT);
                    Orb orb = new Orb(++f.nextOrb, origin, aim.normalize());
                    f.orbs.add(orb);f.shotPoseUntil=now+8;
                    f.cues.add(new Frame(orb.id, Stage.LAUNCH, origin, origin, orb.heading, 0, null));
                    CastingDebug.trace(caster, origin, origin.add(orb.heading), 0);
                    level.playSound(null,caster.blockPosition(),SoundEvents.BEACON_POWER_SELECT,SoundSource.HOSTILE,.9F,1.55F);
                }
            }
        }
        tickOrbs(level,caster,f);
        LindverAerialAssaultPacket.publish(level, caster, f.visualId, f.cues);
    }
    private static Vec3 findLanding(ServerLevel level,LindverEntity caster) {
        for(double radius:new double[]{0,3,6})for(int i=0;i<(radius==0?1:8);i++) {
            double a=i*Math.PI/4,x=caster.getX()+Math.cos(a)*radius,z=caster.getZ()+Math.sin(a)*radius;
            Vec3 top=new Vec3(x,caster.getY()+.5D,z),bottom=new Vec3(x,Math.max(level.getMinBuildHeight()+1,caster.getY()-32),z);
            if(!LindverMidSkillSupport.loaded(level,new AABB(top,bottom)))continue;
            HitResult floor=level.clip(new ClipContext(top,bottom,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster));
            if(floor.getType()==HitResult.Type.MISS)continue;
            Vec3 feet=new Vec3(x,floor.getLocation().y+.035D,z);
            if(LindverMidSkillSupport.safeFloor(level,caster,feet))return feet;
        }
        return null;
    }
    private static boolean clearRay(ServerLevel level,LindverEntity caster,Vec3 from,Vec3 to) {
        return level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster)).getType()==HitResult.Type.MISS;
    }
    private static void tickOrbs(ServerLevel level,LindverEntity caster,Flight f) {
        Iterator<Orb> iterator=f.orbs.iterator();
        while(iterator.hasNext()) {
            if(!caster.isAlive()||caster.isRemoved()||!isActive(caster))return;
            Orb orb=iterator.next();Vec3 start=orb.pos,end=start.add(orb.heading.scale(ORB_SPEED));
            if(++orb.ticks>58||!LindverMidSkillSupport.loaded(level,new AABB(start,end).inflate(BLAST_RADIUS))) {
                f.cues.add(new Frame(orb.id, Stage.CANCEL, start, start, orb.heading, 0, null));
                iterator.remove();
                continue;
            }
            var wall=level.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster));
            Vec3 stop=wall.getType()==HitResult.Type.MISS?end:wall.getLocation(),contact=null;
            double nearest=start.distanceToSqr(stop)+1e-6D;
            for(LivingEntity victim:level.getEntitiesOfClass(LivingEntity.class,new AABB(start,stop).inflate(.8D),
                    entity->LindverTacticalAI.isEnemy(level,caster,entity))) {
                AABB box=victim.getBoundingBox().inflate(.55D);
                Vec3 hit=box.contains(start)?start:box.clip(start,stop).orElse(null);
                if(hit!=null&&start.distanceToSqr(hit)<nearest&&clearRay(level,caster,start,victim.getBoundingBox().getCenter())) {
                    nearest=start.distanceToSqr(hit);contact=hit;
                }
            }
            Vec3 visible=contact==null?stop:contact;
            if(contact!=null||wall.getType()!=HitResult.Type.MISS) {
                Vec3 center = visible.subtract(orb.heading.scale(.02D));
                f.cues.add(new Frame(orb.id, Stage.IMPACT, start, center, orb.heading,
                        (float) ((orb.ticks - 1) * ORB_SPEED + start.distanceTo(visible)),
                        contact == null ? wall.getDirection() : null));
                iterator.remove();
                explode(level,caster,f,center);
            } else {
                orb.pos=end;
                if (orb.ticks == 1 || orb.ticks % 3 == 0)
                    f.cues.add(new Frame(orb.id, Stage.FLIGHT, start, end, orb.heading, (float) (orb.ticks * ORB_SPEED), null));
            }
        }
    }
    private static void explode(ServerLevel level,LindverEntity caster,Flight f,Vec3 center) {
        level.playSound(null,center.x,center.y,center.z,SoundEvents.GENERIC_EXPLODE,SoundSource.HOSTILE,.85F,1.45F);
        for(LivingEntity victim:level.getEntitiesOfClass(LivingEntity.class,new AABB(center,center).inflate(BLAST_RADIUS),
                entity->LindverTacticalAI.isEnemy(level,caster,entity))) {
            AABB b=victim.getBoundingBox();
            Vec3 closest=new Vec3(Mth.clamp(center.x,b.minX,b.maxX),Mth.clamp(center.y,b.minY,b.maxY),Mth.clamp(center.z,b.minZ,b.maxZ));
            if(closest.distanceToSqr(center)>BLAST_RADIUS*BLAST_RADIUS||!clearRay(level,caster,center,b.getCenter()))continue;
            float magic=(float)Math.min(Float.MAX_VALUE,36.0D+victim.getMaxHealth()*0.02D);
            int frames=victim.invulnerableTime;boolean hit;
            try {
                victim.invulnerableTime=0;
                hit=LindverCombatController.dealAttributedDamage(caster,victim,caster.damageSources().source(DamageTypes.MAGIC,caster),magic);
                victim.invulnerableTime=0;
                hit|=LindverCombatController.dealAttributedDamage(caster,victim,caster.damageSources().source(ModDamageTypes.SHENRON_VOID,caster),2.0F);
            } finally { victim.invulnerableTime=Math.max(frames,victim.invulnerableTime); }
            if(hit)reward(caster,f);
        }
    }
    private static void reward(LindverEntity caster,Flight f) {
        if(!f.rageRewarded) { f.rageRewarded=true;LindverRageSystem.onSkillHit(caster); }
    }
    public static void finish(LindverEntity caster) {
        Flight f=FLIGHTS.get(caster.getUUID());
        boolean own=f!=null&&f.caster==caster;
        if(!own&&LindverCombatController.getCurrentSkillId(caster)!=12)return;
        if(own){FLIGHTS.remove(caster.getUUID());
            for (Orb orb : f.orbs)
                f.cues.add(new Frame(orb.id, Stage.CANCEL, orb.pos, orb.pos, orb.heading, 0, null));
            LindverAerialAssaultPacket.publish(f.level, caster, f.visualId, f.cues);
            LindverCombatController.recordNativeOutcome(caster,12,caster.isAlive()&&!ShenronStunHandler.isStunned(caster)
                    &&com.bich.shenron.temporal.TemporalEntityTime.time(caster)-f.start>=LindverLateSkillRules.AERIAL_WORLD_TICKS);}
        caster.setDeltaMovement(Vec3.ZERO);caster.setNoGravity(false);caster.fallDistance=0;
        caster.setCombatAnimationActive(false);caster.setLateSkillPose(LindverLateSkillRules.NONE);caster.getNavigation().stop();
    }
    public static void levelUnloaded(ServerLevel level) {
        for(Flight flight:new ArrayList<>(FLIGHTS.values()))if(flight.level==level)finish(flight.caster);
    }
}
