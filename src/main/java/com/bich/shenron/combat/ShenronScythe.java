package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3f;
import java.util.*;

/** Skill 32 cast lifecycle and server-side blade sweep. */
@EventBusSubscriber(modid="shenronvoid")
public final class ShenronScythe {
    public static final int CHARGE=ScythePose.CHARGE,SWING_END=ScythePose.IMPACT,END=ScythePose.END;
    private static final String GRAVITY="ShenronScythePreviousGravity";
    private static final Map<ShenronBossEntity,State> STATES=new WeakHashMap<>();
    private static final DustParticleOptions VOID=new DustParticleOptions(new Vector3f(.40F,.10F,.67F),1.3F);
    private static final DustParticleOptions SILVER=new DustParticleOptions(new Vector3f(.86F,.81F,1),1.0F);
    private static final class State {
        final Vec3 anchor;final boolean gravity;final Set<UUID> hit=new HashSet<>();
        LivingEntity focus;int last=-1;boolean armed,lost,locked,hitSound;
        State(ShenronBossEntity b){anchor=b.position();gravity=b.isNoGravity();focus=b.getTarget();}
    }
    private ShenronScythe(){ }
    /** Sample a point in the authored weapon rig, in world coordinates. */
    public static Vec3 point(ShenronBossEntity boss,double age,double x,double y){
        return ScythePose.sample(active(boss)?boss.getScytheAnchor():boss.position(),boss.getScytheYaw(),age,boss.getScytheFloor()).world(ScythePose.nativePoint(x,y,0));
    }
    public static boolean active(ShenronBossEntity b){double age=b.scytheAge(0);return age>=0&&age<END;}
    public static void begin(ShenronBossEntity boss){
        if(!(boss.level() instanceof ServerLevel)||!boss.isAlive()||active(boss))return;
        ScytheBladeGeometry.cubeCount(); // Parse/cache the collider at summon, never during the strike.
        State state=new State(boss);STATES.put(boss,state);
        boss.getPersistentData().putBoolean(GRAVITY,state.gravity);
        boss.setScytheStart(boss.level().getGameTime());boss.setScytheYaw(boss.getYRot());boss.setScytheGroundImpact(false);
        boss.setScytheFloor(3.5F);boss.setScytheAnchor(state.anchor);boss.setScytheLocked(true);
        boss.stopTriggeredAnim("attack_controller", "abyss_scythe");
        hold(boss,state);
        ((ServerLevel)boss.level()).playSound(null,boss.blockPosition(),SoundEvents.BEACON_ACTIVATE,SoundSource.HOSTILE,1.5F,.6F);
    }
    private static void hold(ShenronBossEntity boss,State state){
        boss.getNavigation().stop();boss.getMoveControl().setWantedPosition(state.anchor.x,state.anchor.y,state.anchor.z,0);
        boss.setPos(state.anchor);boss.setNoGravity(true);boss.setDeltaMovement(Vec3.ZERO);boss.fallDistance=0;
    }
    public static int tick(ShenronBossEntity boss,LivingEntity focus){
        State state=STATES.get(boss);int age=(int)boss.scytheAge(0);
        if(state==null||age<0)return 0;
        if(!boss.isAlive()||boss.isRemoved()||boss.isAwakening()||boss.isDeathCharging()||boss.isDeathCinematic()||boss.isDeathLanding()
                ||ShenronStunHandler.isStunned(boss)||!boss.canUseFullPhase5Skills()||age>=END){stop(boss);return 0;}
        if(state.last!=age&&!state.locked){
            if(state.focus==null&&age<CHARGE)state.focus=focus;
            boolean valid=boss.isValidCombatTarget(state.focus)&&!allied(boss,state.focus);
            if(!valid){
                state.lost=true;boss.setScytheLocked(false);boss.setPhase2FlightMovementLocked(false);boss.setNoGravity(state.gravity);
            }
            if(valid&&!state.lost){
                Vec3 delta=state.focus.position().subtract(state.anchor);
                float height=(float)Math.clamp(state.focus.getBoundingBox().getCenter().y-state.anchor.y,-29,29);
                boss.setScytheFloor(Mth.approach(boss.getScytheFloor(),height,.65F));
                if(delta.horizontalDistanceSqr()>1e-8){
                    float aim=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
                    boss.setScytheYaw(Mth.approachDegrees(boss.getScytheYaw(),aim,8));
                }
            }
            if(age>=CHARGE){state.locked=true;state.armed=valid&&!state.lost;}
        }
        if(boss.isScytheMovementLocked())hold(boss,state);
        boss.setYRot(boss.getScytheYaw());boss.setYBodyRot(boss.getScytheYaw());boss.setYHeadRot(boss.getScytheYaw());
        if(state.last==age)return END-age;
        ServerLevel level=(ServerLevel)boss.level();
        if(age>=8&&age<CHARGE&&age%8==0){
            Vec3 eye=sample(boss,state,age).world(ScythePose.EYE);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,eye.x,eye.y,eye.z,4,.45,.45,.45,.03);
        }
        if(age>=CHARGE&&age<=SWING_END) {
            var frame=sample(boss,state,age);
            if(age>=CHARGE+3&&state.last<CHARGE+3){
                Vec3 origin=frame.pivot().lerp(frame.world(ScythePose.TIP),.5);
                level.playSound(null,origin.x,origin.y,origin.z,SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.HOSTILE,2F,.65F);
            }
            if(age%2==0&&ScythePose.speed(age)>.08) {
                var previous=sample(boss,state,age-1);
                emitWake(level, CastingSockets.scythe(CastingSockets.Socket.WEAPON_TIP, previous),
                        CastingSockets.scythe(CastingSockets.Socket.WEAPON_TIP, frame));
                emitWake(level, CastingSockets.scythe(CastingSockets.Socket.WEAPON_EDGE, previous),
                        CastingSockets.scythe(CastingSockets.Socket.WEAPON_EDGE, frame));
            }
        } else if(age>SWING_END&&age%4==0) {
            Vec3 p=sample(boss,state,age).world(ScythePose.EYE);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,p.x,p.y,p.z,3,.3,.3,.3,.03);
        }
        if(state.armed&&age>=CHARGE&&state.last<SWING_END){
            if(state.last<CHARGE)ShenronPhase2CombatGoal.nativeReleased(boss,"ABYSS_SCYTHE");
            if (state.last < CHARGE + 8 && age >= CHARGE + 8) {
                ArenaResonance.impact(boss, ArenaResonanceProfile.ABYSS_SCYTHE,
                        sample(boss, state, CHARGE + 8).world(ScythePose.TIP));
            }
            if(!sweep(boss,state,level,Math.max(CHARGE,state.last),Math.min(SWING_END,age)))return 0;
        }
        state.last=age;return END-age;
    }

    private static ScythePose.Frame sample(ShenronBossEntity boss,State state,double age){
        return ScythePose.sample(state.anchor,boss.getScytheYaw(),age,boss.getScytheFloor());
    }

    private static boolean allied(ShenronBossEntity boss,LivingEntity entity){
        return entity.isAlliedTo(boss)||boss.isAlliedTo(entity);
    }

    private static void emitWake(ServerLevel level,Vec3 from,Vec3 to){
        Vec3 motion=to.subtract(from).normalize();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL,from.x,from.y,from.z,0,motion.x,motion.y,motion.z,.22);
    }

    private record BladeSample(ScythePose.Frame frame,AABB bounds) { }

    private static boolean sweep(ShenronBossEntity boss,State state,ServerLevel level,double from,double to){
        // At peak speed the edge travels several blocks per tick. Bound the
        // distance between substeps across the entire arc, including skipped ticks.
        int slices=Math.max(1,(int)Math.ceil(ScythePose.angularTravelBound(from,to)*ScythePose.RANGE*16));
        List<BladeSample> samples=new ArrayList<>(slices+1);
        AABB swept=null;
        for(int step=0;step<=slices;step++){
            var frame=sample(boss,state,from+(to-from)*step/slices);
            AABB bounds=frame.bladeBounds().inflate(1e-7);
            samples.add(new BladeSample(frame,bounds));
            swept=swept==null?bounds:swept.minmax(bounds);
        }
        var victims=level.getEntitiesOfClass(LivingEntity.class,swept,
                v->v!=boss&&boss.isValidCombatTarget(v)&&!allied(boss,v)&&!state.hit.contains(v.getUUID()));
        List<AABB> blocks=new ArrayList<>();
        if(!boss.getScytheGroundImpact())
            for(var shape:level.getBlockCollisions(boss,swept))blocks.addAll(shape.toAabbs());
        var source=boss.damageSources().source(ModDamageTypes.SHENRON_VOID,boss);
        for(var blade:samples){
            for(var v:victims){
                if(state.hit.contains(v.getUUID())||!boss.isValidCombatTarget(v)||allied(boss,v))continue;
                AABB box=v.getBoundingBox();
                if(!blade.bounds.intersects(box)||!ScytheBladeGeometry.intersects(blade.frame,box))continue;
                state.hit.add(v.getUUID());
                int old=v.invulnerableTime;
                v.invulnerableTime=0;
                boolean landed;
                try{landed=ShenronCombatDamage.exactBudget(source,()->v.hurt(source,(float)ScythePose.damage(v.getMaxHealth())));}
                finally{if(v.isAlive()&&!v.isRemoved())v.invulnerableTime=Math.max(old,v.invulnerableTime);}
                if(landed){
                    Vec3 p=box.getCenter();
                    level.sendParticles(VOID,p.x,p.y,p.z,5,.22,.25,.22,.035);
                    level.sendParticles(SILVER,p.x,p.y,p.z,2,.16,.18,.16,.025);
                    if(!state.hitSound){
                        state.hitSound=true;
                        level.playSound(null,p.x,p.y,p.z,SoundEvents.PLAYER_ATTACK_STRONG,SoundSource.HOSTILE,1.15F,.76F);
                    }
                }
                if(STATES.get(boss)!=state||!boss.isAlive())return false;
            }
            if(!boss.getScytheGroundImpact())for(var block:blocks){
                if(!blade.bounds.intersects(block)||!ScytheBladeGeometry.intersects(blade.frame,block))continue;
                boss.setScytheGroundImpact(true);
                Vec3 p=block.getCenter();
                level.sendParticles(VOID,p.x,p.y,p.z,10,.28,.28,.28,.04);
                level.playSound(null,p.x,p.y,p.z,SoundEvents.ANVIL_HIT,SoundSource.HOSTILE,.85F,.85F);
                break;
            }
        }
        return true;
    }

    public static void stop(ShenronBossEntity boss){
        State state=STATES.remove(boss);
        if(state!=null){boss.setNoGravity(state.gravity);boss.setDeltaMovement(Vec3.ZERO);boss.fallDistance=0;}
        else if(boss.getPersistentData().contains(GRAVITY))boss.setNoGravity(boss.getPersistentData().getBoolean(GRAVITY));
        if(state!=null||boss.getPersistentData().contains(GRAVITY))boss.setPhase2FlightMovementLocked(false);
        boss.getPersistentData().remove(GRAVITY);boss.setScytheStart(-1);boss.setScytheGroundImpact(false);boss.setScytheLocked(false);
    }
    @SubscribeEvent public static void world(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel))return;
        for(var entry:List.copyOf(STATES.entrySet()))if(entry.getKey().level()==event.getLevel())tick(entry.getKey(),entry.getValue().focus);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){if(!event.getLevel().isClientSide&&event.getEntity() instanceof ShenronBossEntity b)stop(b);}
    @SubscribeEvent public static void join(EntityJoinLevelEvent event){
        if(!event.getLevel().isClientSide&&event.getEntity() instanceof ShenronBossEntity b&&b.getPersistentData().contains(GRAVITY))stop(b);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){for(var b:List.copyOf(STATES.keySet()))if(b.level()==event.getLevel())stop(b);}
}
