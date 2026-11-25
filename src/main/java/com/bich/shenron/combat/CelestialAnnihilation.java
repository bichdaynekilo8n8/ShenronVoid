package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Original-caster-only ultimate. A single authoritative 600-world-tick cinematic lease. */
@EventBusSubscriber(modid="shenronvoid")
public final class CelestialAnnihilation {
    public static final int IMPACT=CelestialRules.IMPACT,END=CelestialRules.END;
    private static final String PRESENT="ShenronCelestialPresent",START="ShenronCelestialStart",CENTER="ShenronCelestialCenter",HIT="ShenronCelestialImpacted";
    public record Scene(UUID owner,BlockPos center,long start){public boolean active(long now){return now>=start&&now-start<END;}}
    private static final Map<Level,Map<UUID,Scene>> SCENES=new WeakHashMap<>();
    private CelestialAnnihilation(){ }
    public static synchronized List<Scene> scenes(Level l){var map=SCENES.get(l);return map==null?List.of():List.copyOf(map.values());}
    private static synchronized void put(Level l,Scene s){SCENES.computeIfAbsent(l,k->new HashMap<>()).put(s.owner,s);}
    private static synchronized void remove(Level l,UUID id){var m=SCENES.get(l);if(m!=null){m.remove(id);if(m.isEmpty())SCENES.remove(l);}}
    public static synchronized Scene scene(ShenronBossEntity b){var map=SCENES.get(b.level());return map==null?null:map.get(b.getUUID());}
    public static boolean canStart(ShenronBossEntity b){
        if(b==null||!(b.level() instanceof ServerLevel l)||b.isShadowClone()||b.isPhase3Clone()
                ||b.isPhase5Mirror()||!b.isAlive()||b.isRemoved()||scene(b)!=null
                ||(!b.isFinalRage()&&CelestialTerrain.get(l).pending(b.getUUID())))return false;
        if (com.bich.shenron.command.ForceSkillTest.active(b)) return true;
        return b.canUseFullPhase5Skills()
                &&com.bich.shenron.temporal.TemporalDominion.valid(b)
                &&(b.isFinalRage()?RealityRules.rageWindow(b.getFinalRageTicks(),END,1,2):b.getHealth()<b.getMaxHealth()*.10F);
    }
    private static CelestialPacket packet(Level level,Scene s,boolean present){return new CelestialPacket(level.dimension().location(),s.owner,s.center,s.start,present);}
    private static void broadcast(ServerLevel l,Scene s,boolean present){PacketDistributor.sendToPlayersInDimension(l,packet(l,s,present));}
    public static boolean begin(ShenronBossEntity b){
        if(!canStart(b))return false;var l=(ServerLevel)b.level();Scene s=new Scene(b.getUUID(),b.blockPosition().immutable(),l.getGameTime());
        var tag=b.getPersistentData();tag.putBoolean(PRESENT,true);tag.putLong(START,s.start);tag.putLong(CENTER,s.center.asLong());tag.putBoolean(HIT,false);
        put(l,s);broadcast(l,s,true);l.playSound(null,b.blockPosition(),SoundEvents.WITHER_SPAWN,SoundSource.HOSTILE,3F,.5F);return true;
    }
    public static void abort(ShenronBossEntity b){var s=scene(b);if(s!=null&&b.level() instanceof ServerLevel l)end(l,s);}
    public static int remaining(ShenronBossEntity b){var s=scene(b);return s==null?0:(int)Math.max(0,END-(b.level().getGameTime()-s.start));}
    public static boolean casting(ShenronBossEntity b){return remaining(b)>0;}
    public static void accept(Level l,CelestialPacket p){if(p.present()&&p.start()>=0)put(l,new Scene(p.owner(),p.center(),p.start()));else remove(l,p.owner());}
    private static void end(ServerLevel level,Scene s){
        remove(level,s.owner);Entity e=level.getEntity(s.owner);if(e!=null)e.getPersistentData().remove(PRESENT);broadcast(level,s,false);
    }
    private static void impact(ServerLevel level,ShenronBossEntity boss,Scene s){
        // Persist the latch and the durable terrain job BEFORE invoking damage hooks.
        boss.getPersistentData().putBoolean(HIT,true);
        CelestialTerrain.get(level).enqueue(s.owner,s.center,com.bich.shenron.world.altar.AltarEncounter.bound(boss)?level:null);
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"CELESTIAL_ANNIHILATION");
        Vec3 center=Vec3.atCenterOf(s.center);
        ArenaResonance.impact(boss, ArenaResonanceProfile.CELESTIAL_ANNIHILATION, center);
        PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z,
                CelestialImpactPacket.VIEW_RADIUS, new CelestialImpactPacket(level.dimension().location(),
                        s.owner, s.center, s.start, level.getGameTime()));
        for(LivingEntity victim:level.getEntitiesOfClass(LivingEntity.class,new AABB(s.center).inflate(CelestialRules.RADIUS),v->v!=boss&&boss.isValidCombatTarget(v)&&!v.isAlliedTo(boss))){
            AABB box=victim.getBoundingBox();double dx=Math.max(box.minX-center.x,Math.max(0,center.x-box.maxX));
            double dy=Math.max(box.minY-center.y,Math.max(0,center.y-box.maxY)),dz=Math.max(box.minZ-center.z,Math.max(0,center.z-box.maxZ));
            if(dx*dx+dy*dy+dz*dz>65536)continue;
            // Bypass the current hurt window for this one impact only. Surviving
            // modded entities must not lose their previous invulnerability state.
            int oldWindow=victim.invulnerableTime;
            victim.invulnerableTime=0;
            var source=boss.damageSources().mobAttack(boss);
            try {ShenronCombatDamage.exactBudget(source,()->victim.hurt(source,CelestialRules.DAMAGE));}
            finally {if(victim.isAlive()&&!victim.isRemoved())victim.invulnerableTime=Math.max(oldWindow,victim.invulnerableTime);}
        }
        level.playSound(null,center.x,center.y,center.z,SoundEvents.GENERIC_EXPLODE.value(),SoundSource.HOSTILE,6F,.45F);
        level.playSound(null,center.x,center.y,center.z,SoundEvents.WARDEN_SONIC_BOOM,SoundSource.HOSTILE,3F,.55F);
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){
        Level l=e.getLevel();long now=l.getGameTime();
        for(Scene s:scenes(l)){
            if(l instanceof ServerLevel server){
                Entity entity=server.getEntity(s.owner);
                if(!(entity instanceof ShenronBossEntity b)||!com.bich.shenron.temporal.TemporalDominion.valid(b)||b.isShadowClone()||now-s.start>=END){end(server,s);continue;}
                long age=now-s.start;
                if(age>=IMPACT&&!b.getPersistentData().getBoolean(HIT))impact(server,b,s);
                if(age<IMPACT&&age%40==0)server.playSound(null,s.center,SoundEvents.WARDEN_HEARTBEAT,SoundSource.HOSTILE,2F,.6F+(float)age/600);
            }else if(now-s.start>=END)remove(l,s.owner);
        }
        if(l instanceof ServerLevel server)CelestialTerrain.get(server).tick(server);
    }
    private static void send(ServerPlayer p){for(Scene s:scenes(p.level()))PacketDistributor.sendToPlayer(p,packet(p.level(),s,true));}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer p)send(p);}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){if(e.getEntity() instanceof ServerPlayer p)send(p);}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){if(e.getEntity() instanceof ServerPlayer p)send(p);}
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel level)||!(e.getEntity() instanceof ShenronBossEntity b))return;
        var t=b.getPersistentData();if(!t.getBoolean(PRESENT))return;long start=t.getLong(START);
        if(b.isShadowClone()||!com.bich.shenron.temporal.TemporalDominion.valid(b)||level.getGameTime()-start>=END){t.remove(PRESENT);return;}
        Scene s=new Scene(b.getUUID(),BlockPos.of(t.getLong(CENTER)),start);put(level,s);broadcast(level,s,true);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel level)||!(e.getEntity() instanceof ShenronBossEntity b))return;
        Scene s=scene(b);if(s==null)return;remove(level,s.owner);broadcast(level,s,false);
        if(b.getRemovalReason()!=Entity.RemovalReason.UNLOADED_TO_CHUNK)b.getPersistentData().remove(PRESENT);
    }
    @SubscribeEvent public static synchronized void unload(LevelEvent.Unload e){
        SCENES.remove(e.getLevel());
        if(e.getLevel() instanceof ServerLevel server)CelestialTerrain.get(server).releaseTickets(server);
    }
}
