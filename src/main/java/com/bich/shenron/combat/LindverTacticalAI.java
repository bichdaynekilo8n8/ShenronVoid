package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import com.bich.shenron.combat.LindverMovementPolicy.State;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

/**
 * Server-only tactical layer. This class moves the boss BETWEEN skills only.
 * It never steers the body or teleports after a spear combo has been committed.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid="shenronvoid")
public final class LindverTacticalAI {
    private static final net.minecraft.server.level.TicketType<UUID> PURSUIT_TICKET=
            net.minecraft.server.level.TicketType.create("lindver_pursuit",UUID::compareTo,60);
    private static final java.util.Map<ServerLevel,java.util.Map<UUID,Pursuit>> PURSUERS=new java.util.WeakHashMap<>();
    private static final int SAMPLE=5, FAR_DELAY=20, RETRY=20, WAKE_LEASE=80, WAKE_BACKOFF=100, CAST_LEASE=240;
    private static final double FAR=28, URGENT=64;
    private static final String HOVER_UNTIL="LindverPursuitHoverUntil";
    private static final class Pursuit {
        BlockPos last,ownerPosition;UUID target;net.minecraft.world.level.ChunkPos ticket,ownerTicket,destinationTicket;
        long retry,observed,wakeStarted,wakeRetry,farSince=-1,ownerWakeStarted,ownerWakeRetry,destinationSince,attackWaitSince;
        final java.util.Map<String,Long> logged=new java.util.HashMap<>();
        String status="TARGET_MISSING";
    }
    private static java.util.Map<UUID,Pursuit> pursuers(ServerLevel level) {
        return PURSUERS.computeIfAbsent(level,world->{
            var result=new java.util.HashMap<UUID,Pursuit>();
            for(var saved:PhaseFourEncounterData.get(world).pursuits())if(saved.dimension().equals(world.dimension().location())){
                Pursuit p=new Pursuit();p.last=saved.position();p.target=saved.target();p.ownerPosition=saved.ownerPosition();result.put(saved.body(),p);
            }
            return result;
        });
    }
    private static void rememberPursuer(ServerLevel level,LindverEntity body){
        if(body.isPhaseFiveShadow())return;
        Pursuit p=pursuers(level).computeIfAbsent(body.getUUID(),k->new Pursuit());
        p.last=body.blockPosition();p.observed=level.getGameTime();
        var data=body.getPersistentData();
        if(data.hasUUID(FOCUS_TAG))p.target=data.getUUID(FOCUS_TAG);
        if(data.contains(ShenronPhase4Controller.OWNER_POS_TAG))p.ownerPosition=BlockPos.of(data.getLong(ShenronPhase4Controller.OWNER_POS_TAG));
        if(p.target!=null)PhaseFourEncounterData.get(level).rememberPursuit(new PhaseFourEncounterData.PursuitLocation(
                body.getUUID(),level.dimension().location(),p.last,p.target,p.ownerPosition));
    }
    private static void releaseTickets(ServerLevel level,UUID id,Pursuit p){
        if(p.ticket!=null)level.getChunkSource().removeRegionTicket(PURSUIT_TICKET,p.ticket,2,id);
        if(p.ownerTicket!=null)level.getChunkSource().removeRegionTicket(PURSUIT_TICKET,p.ownerTicket,2,id);
        if(p.destinationTicket!=null)level.getChunkSource().removeRegionTicket(PURSUIT_TICKET,p.destinationTicket,2,id);
        p.ticket=p.ownerTicket=p.destinationTicket=null;
        p.destinationSince=0;
        p.attackWaitSince=0;
    }
    private static void status(ServerLevel level,UUID id,Pursuit p,String reason){
        p.status=reason;
        if(level.getGameTime()>=p.logged.getOrDefault(reason,Long.MIN_VALUE)){
            p.logged.put(reason,level.getGameTime()+100);
            com.bich.shenron.ShenronMod.LOGGER.debug("[Lindver/Pursuit] state={} caster={} target={} source={} retryAt={}",reason,id,p.target,p.last,p.retry);
        }
    }
    public static String describePursuit(LindverEntity body){
        if(!(body.level() instanceof ServerLevel level))return "";
        return describePursuit(level,body.getUUID());
    }
    public static String describePursuit(ServerLevel level,UUID body){
        var map=PURSUERS.get(level);var p=map==null?null:map.get(body);
        return " | Pursuit "+(p==null?"TARGET_MISSING":p.status)+" | Focus "+(p==null?"-":p.target)
                +" | Retry "+(p==null?0:Math.max(0,p.retry-level.getGameTime()))+"t"
                +" | Tickets "+(p==null?0:(p.ticket==null?0:1)+(p.ownerTicket==null?0:1)+(p.destinationTicket==null?0:1));
    }
    /** Read-only diagnostics remain available to the remembered player while the body is cold. */
    public static String describeUnloadedPursuit(ServerLevel level,UUID player){
        for(var entry:pursuers(level).entrySet()){
            var p=entry.getValue();
            if(player.equals(p.target)&&level.getEntity(entry.getKey())==null)
                return "Lindver "+entry.getKey()+" (unloaded)"+describePursuit(level,entry.getKey())+" | Last position "+p.last;
        }
        return null;
    }
    /** A bounded arrival cushion over verified ground, never an attack or permanent flight mode. */
    public static boolean pursuitHoverActive(LindverEntity body){
        long until=body.getPersistentData().getLong(HOVER_UNTIL);
        return until>0&&body.level().getGameTime()<until&&!body.isSummoning()&&!ShenronStunHandler.isStunned(body)
                &&body.level() instanceof ServerLevel level&&isEnemy(level,body,body.getTarget());
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void joined(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event){
        if(event.getLevel() instanceof ServerLevel level&&event.getEntity() instanceof LindverEntity body)rememberPursuer(level,body);
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void observed(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event){
        if(event.getEntity() instanceof LindverEntity body&&body.level() instanceof ServerLevel level&&body.tickCount%5==0)rememberPursuer(level,body);
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void left(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event){
        if(!(event.getEntity() instanceof LindverEntity body)||!(event.getLevel() instanceof ServerLevel level))return;
        // Section tracking can stop BEFORE removal, with a null reason. It is not deletion.
        Entity.RemovalReason removal=body.getRemovalReason();
        if(removal==null||removal==Entity.RemovalReason.UNLOADED_TO_CHUNK){
            rememberPursuer(level,body);var retained=pursuers(level).get(body.getUUID());
            if(retained!=null)status(level,body.getUUID(),retained,"CHUNK_UNLOADED");return;
        }
        var map=PURSUERS.get(level);Pursuit p=map==null?null:map.remove(body.getUUID());
        PhaseFourEncounterData.get(level).forgetPursuit(body.getUUID());
        if(p!=null)ServerWorldTasks.enqueue(level,()->releaseTickets(level,body.getUUID(),p));
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event){PURSUERS.remove(event.getLevel());}
    /** World-clock rescue continues when the entity itself is outside simulation distance. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void pursuitTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level)||level.getGameTime()%SAMPLE!=0)return;
        var map=pursuers(level);if(map.isEmpty())return;long now=level.getGameTime();
        for(var entry:java.util.List.copyOf(map.entrySet())){
            UUID id=entry.getKey();Pursuit p=entry.getValue();
            LindverEntity body=level.getEntity(id) instanceof LindverEntity b?b:null;
            if(body!=null){
                rememberPursuer(level,body);
                if(!body.isAlive()||body.isPhaseFiveShadow()){releaseTickets(level,id,p);map.remove(id);PhaseFourEncounterData.get(level).forgetPursuit(id);continue;}
                if(!adaptive(body)||body.isNoAi()||body.isSummoning()){releaseTickets(level,id,p);continue;}
                var data=body.getPersistentData();
                UUID aggressor=data.hasUUID("ShenronVoidLindverLastAttacker")?data.getUUID("ShenronVoidLindverLastAttacker"):null;
                LivingEntity focus=selectTarget(level,body,aggressor);
                if(focus!=null){
                    if(!focus.getUUID().equals(p.target))p.farSince=-1;
                    remember(data,focus);p.target=focus.getUUID();if(!LindverCombatController.hasActiveAttack(body))body.setTarget(focus);
                }
            }
            Entity found=p.target==null?null:level.getServer().getPlayerList().getPlayer(p.target);
            if(found==null&&p.target!=null)found=level.getEntity(p.target);
            if(p.target!=null&&body!=null&&com.bich.shenron.world.altar.AltarEncounter.bound(body)
                    &&!com.bich.shenron.world.altar.AltarEncounter.affects(body,found)){
                releaseTickets(level,id,p);
                p.target=null;p.farSince=-1;
                body.getPersistentData().remove(FOCUS_TAG);
                PhaseFourEncounterData.get(level).forgetPursuit(id);
                continue;
            }
            if(!(found instanceof LivingEntity target)||!target.isAlive()||target.isRemoved()
                    ||target instanceof Player player&&(player.isCreative()||player.isSpectator())){
                releaseTickets(level,id,p);p.farSince=-1;status(level,id,p,"TARGET_MISSING");continue;
            }
            if(target.level()!=level){releaseTickets(level,id,p);p.farSince=-1;status(level,id,p,"TARGET_MISSING");continue;} // Retain UUID for a returning player.
            double distance=body==null?Double.POSITIVE_INFINITY:body.distanceToSqr(target);
            if(distance>FAR*FAR){if(p.farSince<0)p.farSince=now;}else p.farSince=-1;
            boolean rescue=body==null||!level.isPositionEntityTicking(body.blockPosition())
                    ||distance>URGENT*URGENT||p.farSince>=0&&now-p.farSince>=FAR_DELAY||Math.abs(body.getY()-target.getY())>8
                    ||body.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)&&ShenronPhase4Controller.findOwner(body)==null
                    ||body.getPersistentData().getInt(LOST_SIGHT_TAG)>=40||body.getPersistentData().getInt(STUCK_TICKS_TAG)>=35;
            if(!rescue){releaseTickets(level,id,p);continue;}
            if(p.last!=null&&(body==null||!level.isPositionEntityTicking(body.blockPosition()))){
                if(now<p.wakeRetry)continue;
                if(p.wakeStarted==0)p.wakeStarted=now;
                if(now-p.wakeStarted>=WAKE_LEASE){releaseTickets(level,id,p);p.wakeStarted=0;p.wakeRetry=now+WAKE_BACKOFF;status(level,id,p,"CHUNK_UNLOADED");continue;}
                var chunk=new net.minecraft.world.level.ChunkPos(p.last);
                if(p.ticket!=null&&!p.ticket.equals(chunk))releaseTickets(level,id,p);
                p.ticket=chunk;level.getChunkSource().addRegionTicket(PURSUIT_TICKET,chunk,2,id);
            }
            if(body==null){status(level,id,p,"CHUNK_UNLOADED");continue;}
            if(level.isPositionEntityTicking(body.blockPosition()))p.wakeStarted=0;
            if(body.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)&&ShenronPhase4Controller.findOwner(body)==null){
                status(level,id,p,"OWNER_UNRESOLVED");
                if(now<p.ownerWakeRetry)continue;
                if(p.ownerWakeStarted==0)p.ownerWakeStarted=now;
                if(now-p.ownerWakeStarted>=WAKE_LEASE){releaseTickets(level,id,p);p.ownerWakeStarted=0;p.ownerWakeRetry=now+WAKE_BACKOFF;continue;}
                if(p.ownerPosition!=null){
                    var at=new net.minecraft.world.level.ChunkPos(p.ownerPosition);
                    if(p.ownerTicket!=null&&!p.ownerTicket.equals(at))level.getChunkSource().removeRegionTicket(PURSUIT_TICKET,p.ownerTicket,2,id);
                    p.ownerTicket=at;level.getChunkSource().addRegionTicket(PURSUIT_TICKET,at,2,id);
                }continue;
            }
            p.ownerWakeStarted=0;
            if(!isEnemy(level,body,target)){releaseTickets(level,id,p);p.target=null;continue;}
            // Waking source/owner chunks is allowed immediately; a 28..64-block teleport
            // still requires the full observation window, including stalled/occluded paths.
            if(distance>FAR*FAR&&distance<=URGENT*URGENT&&now-p.farSince<FAR_DELAY)continue;
            if(ShenronStunHandler.isStunned(body)||now<p.retry)continue;
            if(LindverCombatController.hasActiveAttack(body)){
                status(level,id,p,"ATTACK_LOCK");
                // Only real escape triggers an interrupt. Laser retains its committed charge/fire;
                // it has a bounded 160-world-tick lifecycle, then rescue proceeds immediately.
                if(distance<=FAR*FAR)continue;
                if(p.attackWaitSince==0)p.attackWaitSince=now;
                if(!LindverCombatController.interruptForPursuit(level,body,now-p.attackWaitSince>=CAST_LEASE)){
                    // A finite committed action must keep simulating, even after its player leaves.
                    // Refresh only inside this bounded wait; expired actions use the same native finish.
                    var source=new net.minecraft.world.level.ChunkPos(body.blockPosition());
                    if(p.ticket!=null&&!p.ticket.equals(source))level.getChunkSource().removeRegionTicket(PURSUIT_TICKET,p.ticket,2,id);
                    p.ticket=source;level.getChunkSource().addRegionTicket(PURSUIT_TICKET,source,2,id);continue;
                }
            }
            p.attackWaitSince=0;
            // Independent of attack cooldown, tactical recovery and ground navigation ownership.
            p.retry=now+RETRY;
            var destination=new net.minecraft.world.level.ChunkPos(target.blockPosition());
            if(p.destinationTicket!=null&&!p.destinationTicket.equals(destination)){
                level.getChunkSource().removeRegionTicket(PURSUIT_TICKET,p.destinationTicket,2,id);p.destinationSince=0;
            }
            if(p.destinationSince==0)p.destinationSince=now;
            if(now-p.destinationSince>=WAKE_LEASE){releaseTickets(level,id,p);p.retry=now+WAKE_BACKOFF;status(level,id,p,"CHUNK_UNLOADED");continue;}
            p.destinationTicket=destination;level.getChunkSource().addRegionTicket(PURSUIT_TICKET,destination,2,id);
            if(!level.isPositionEntityTicking(target.blockPosition())){status(level,id,p,"CHUNK_UNLOADED");continue;}
            if(emergencyTeleport(level,body,target)){
                p.last=body.blockPosition();body.setTarget(target);body.getPersistentData().putInt(LOST_SIGHT_TAG,0);body.getPersistentData().putInt(STUCK_TICKS_TAG,0);
                ShenronBossEntity owner=ShenronPhase4Controller.findOwner(body);if(owner!=null)owner.trackPhaseFourBody(body);
                rememberPursuer(level,body);p.farSince=-1;status(level,id,p,"TELEPORT_SUCCESS");
                releaseTickets(level,id,p);
            }else{
                status(level,id,p,level.isPositionEntityTicking(target.blockPosition())?"NO_SAFE_POSITION":"CHUNK_UNLOADED");
                // Every failed attempt is a bounded lease. Never keep source/owner chunks ticking while retrying.
                releaseTickets(level,id,p);
            }
        }
    }
    private static final String FOCUS_TAG = "ShenronVoidLindverFocus";
    private static final String BLINK_READY_TAG = "ShenronVoidLindverBlinkReady";
    private static final String LOST_SIGHT_TAG = "ShenronVoidLindverLostSight";
    private static final String NEXT_PATH_TAG = "ShenronVoidLindverNextPath";
    private static final String ORBIT_SIDE_TAG = "ShenronVoidLindverOrbitSide";
    private static final String ORBIT_UNTIL_TAG = "ShenronVoidLindverOrbitUntil";
    private static final String LAST_X_TAG = "ShenronVoidLindverLastX";
    private static final String LAST_Y_TAG = "ShenronVoidLindverLastY";
    private static final String LAST_Z_TAG = "ShenronVoidLindverLastZ";
    private static final String STUCK_TICKS_TAG = "ShenronVoidLindverStuckTicks";
    private static final String DODGE_READY_TAG = "ShenronVoidLindverDodgeReady";
    private static final String DODGE_UNTIL_TAG = "ShenronVoidLindverDodgeUntil";
    private static final String ORBIT_REST_TAG = "ShenronVoidLindverOrbitRest";
    private static final double SCAN_RANGE = 128.0D;
    private static final double SPEAR_REACH = 5.0D;
    private static final double MAX_LEAD = 1.2D;
    private static final java.util.Map<LindverEntity,LindverSkillSelectionRules.Behavior> BRAINS=new java.util.WeakHashMap<>();
    public static boolean adaptive(LindverEntity boss){return !boss.isPhaseFiveShadow()
            &&!com.bich.shenron.command.ForceSkillTest.active(boss);}
    public static LindverSkillSelectionRules.Behavior behavior(LindverEntity boss){
        return BRAINS.computeIfAbsent(boss,ignored->new LindverSkillSelectionRules.Behavior());
    }
    public static void clear(LindverEntity boss){BRAINS.remove(boss);}
    public static LindverSkillSelectionRules.Context context(LindverEntity boss,LivingEntity target){
        if(target==null)return null;
        boolean sight=boss.hasLineOfSight(target);Vec3 delta=target.position().subtract(boss.position());
        Vec3 radial=delta.multiply(1,0,1).normalize(),motion=sight?target.getDeltaMovement():Vec3.ZERO;
        if(!Double.isFinite(motion.lengthSqr()))motion=Vec3.ZERO;
        float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        boolean healing=sight&&target.isUsingItem()&&(target.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.EAT
                ||target.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.DRINK);
        double side=motion.x*radial.z-motion.z*radial.x;
        return new LindverSkillSelectionRules.Context(target.getUUID(),delta.length(),delta.y,sight,
                motion.horizontalDistanceSqr()>.01,sight&&target.isBlocking(),healing,motion.dot(radial)>.06,
                Math.abs(side)>.06?Math.signum(side):0,boss.getHealth()/Math.max(1F,boss.getMaxHealth()),
                LindverRageSystem.getRage(boss),LindverDeathMarkSystem.stacks(boss,target),
                ShenronStunHandler.isStunned(target),Math.abs(Mth.wrapDegrees(yaw-boss.getYRot())));
    }
    public static void observe(LindverEntity boss){
        if(!adaptive(boss))return;
        if(boss.tickCount%LindverSkillSelectionRules.SAMPLE_TICKS!=0)return;
        long now=com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        LivingEntity target=boss.getTarget();
        if(!(boss.level() instanceof ServerLevel level)||!isEnemy(level,boss,target)){behavior(boss).lost(now);return;}
        behavior(boss).observe(context(boss,target),LindverCombatController.hasActiveAttack(boss),now);
    }
    public static void trapHit(LindverEntity boss,LivingEntity victim){
        if(adaptive(boss))behavior(boss).trapHit(victim.getUUID(),com.bich.shenron.temporal.TemporalEntityTime.time(boss));
    }

    private LindverTacticalAI() {}

    /** Latest aggressor wins; otherwise retain the previous victim across distance. */
    public static LivingEntity selectTarget(ServerLevel level, LindverEntity boss, UUID aggressor) {
        CompoundTag data = boss.getPersistentData();
        LivingEntity victim = findById(level, aggressor);
        if (isEnemy(level, boss, victim)) {
            remember(data, victim);
            return victim;
        }
        LivingEntity previous = data.hasUUID(FOCUS_TAG)
                ? findById(level, data.getUUID(FOCUS_TAG)) : null;
        if (!isEnemy(level, boss, previous)) previous = null;
        LivingEntity current = boss.getTarget();
        if (previous == null && isEnemy(level, boss, current)) previous = current;
        if(previous!=null)return previous;
        LivingEntity nearest = level.getEntitiesOfClass(ServerPlayer.class,
                boss.getBoundingBox().inflate(SCAN_RANGE),
                player -> isEnemy(level, boss, player)).stream()
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(boss)))
                .orElse(null);
        victim = nearest;
        if (victim != null) remember(data, victim);
        // An offline/unloaded target is temporarily unresolved, not forgotten.
        return victim;
    }

    private static void remember(CompoundTag data, LivingEntity enemy) {
        data.putUUID(FOCUS_TAG, enemy.getUUID());
    }

    private static LivingEntity findById(ServerLevel level, UUID id) {
        if (id == null) return null;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
        Entity entity = player == null ? level.getEntity(id) : player;
        return entity instanceof LivingEntity living ? living : null;
    }

    /** Alliance is independent of whether AI may select or pursue an entity. */
    private static boolean isCombatAlly(ServerLevel level, LindverEntity boss, Entity other) {
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(boss);
        UUID ownerId = boss.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                ? boss.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG) : null;
        return other == boss || other instanceof LindverEntity
                || (ownerId != null && ownerId.equals(other.getUUID()))
                || (other instanceof ShenronBossEntity shenron && ownerId != null
                    && ownerId.equals(shenron.getAllianceRootUUID()))
                || other == owner
                || (owner != null && owner.isAlliedTo(other))
                || boss.isAlliedTo(other);
    }

    /** A valid incoming hit need not come from an AI-selectable target.
     * Creative players and mod/fake-player projectile owners can damage a real
     * Lindver; this does not make them eligible for pursuit or outgoing damage.
     */
    static boolean canReceiveDamageFrom(ServerLevel level, LindverEntity boss, LivingEntity attacker) {
        if (level == null || boss == null || attacker == null) return false;
        // Keep the one-shot Phase V shadows' original locked-victim policy.
        if (boss.isPhaseFiveShadow()) return isEnemy(level, boss, attacker);
        return !(attacker instanceof Player player && player.isSpectator())
                && !isCombatAlly(level, boss, attacker);
    }

    public static boolean isEnemy(ServerLevel level, LindverEntity boss, LivingEntity enemy) {
        if (boss == null || level == null) return false;
        return enemy != null && enemy != boss && enemy.isAlive() && !enemy.isRemoved()
                && com.bich.shenron.world.altar.AltarEncounter.affects(boss, enemy)
                && enemy.level() == level
                && (!boss.isPhaseFiveShadow()
                    || (boss.isPhaseFiveUltimateShadow()
                        ? ShenronPhase5LindverUltimateShadow.mayDamage(level, boss, enemy)
                        : ShenronPhase5LindverShadow.isLockedVictim(boss, enemy)))
                // Shenron's clones, wardens and other allied summons share its alliance.
                // Vanilla team checks on Lindver itself do not know the linked owner.
                && !isCombatAlly(level, boss, enemy)
                && !(enemy instanceof Player player
                        && (player.isCreative() || player.isSpectator()))
                &&(!(enemy instanceof ServerPlayer player)||!adaptive(boss)
                    ||level.getServer().getPlayerList().getPlayer(player.getUUID())==player);
    }

    /**
     * Keep a living spear-fighting distance instead of running in a straight line.
     * Path requests are deliberately staggered, while genuine stalls, cover and
     * escape attempts are solved by the collision-checked blink.
     */
    public static void pursue(ServerLevel level, LindverEntity boss, LivingEntity target) {
        if (!boss.isGroundMovementAllowed()) return;
        if (!isEnemy(level, boss, target)) {
            boss.getNavigation().stop();
            boss.setMovementState(State.IDLE);
            return;
        }
        if(adaptive(boss)&&boss.hasLineOfSight(target))aimAt(boss,target,0,false);
        if (!boss.onGround()) {
            boss.getNavigation().stop();
            boss.setMovementState(State.LANDING);
            return;
        }
        CompoundTag data = boss.getPersistentData();
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        LindverSkillSelectionRules.Behavior brain=adaptive(boss)?behavior(boss):null;
        boolean visible = boss.hasLineOfSight(target);
        int lost = visible ? 0 : Math.min(100, data.getInt(LOST_SIGHT_TAG) + 1);
        data.putInt(LOST_SIGHT_TAG, lost);
        double dx = target.getX() - boss.getX();
        double dz = target.getZ() - boss.getZ();
        double distance = Math.hypot(dx, dz);

        // A short sidestep is a locomotion decision, never a damage immunity roll.
        if (visible && distance < 7.0D && target.swinging
                && now >= data.getLong(DODGE_READY_TAG)) {
            data.putLong(DODGE_UNTIL_TAG, now + 10);
            data.putLong(DODGE_READY_TAG, now + 55 + boss.getRandom().nextInt(26));
        }
        int side = data.getInt(ORBIT_SIDE_TAG);
        if (side == 0 || now >= data.getLong(ORBIT_REST_TAG)) {
            side = boss.getRandom().nextBoolean() ? 1 : -1;
            data.putInt(ORBIT_SIDE_TAG, side);
            data.putLong(ORBIT_UNTIL_TAG, now + 20 + boss.getRandom().nextInt(21));
            data.putLong(ORBIT_REST_TAG, now + 55 + boss.getRandom().nextInt(31));
        }
        State previous = boss.getMovementState();
        State next = LindverMovementPolicy.choose(previous, distance,
                target.getY() - boss.getY(), visible,
                now < data.getLong(DODGE_UNTIL_TAG), now < data.getLong(ORBIT_UNTIL_TAG));
        if(brain!=null){
            if(brain.state()==LindverSkillSelectionRules.CombatState.REPOSITION
                    ||brain.intent()==LindverSkillSelectionRules.Intent.FLANK
                    ||brain.intent()==LindverSkillSelectionRules.Intent.RAGE_PREPARE)next=State.ORBIT;
            if(brain.intent()==LindverSkillSelectionRules.Intent.DISENGAGE)next=State.RETREAT;
            if(brain.intent()==LindverSkillSelectionRules.Intent.PURSUE)next=State.APPROACH;
            if(brain.opportunity.active())next=distance<brain.opportunity.range(5)-1?State.RETREAT:State.APPROACH;
        }
        boss.setMovementState(next);
        // Only the head follows the enemy; MoveControl owns the walking direction.
        boss.getLookControl().setLookAt(target, 20.0F, 25.0F);

        if (!data.contains(LAST_X_TAG)) rememberPosition(data, boss);
        if (boss.tickCount % 5 == 0) {
            double movedX = boss.getX() - data.getDouble(LAST_X_TAG);
            double movedZ = boss.getZ() - data.getDouble(LAST_Z_TAG);
            boolean wantsPath = next != State.HOLD && next != State.IDLE;
            int stalled = wantsPath && movedX * movedX + movedZ * movedZ < 0.025D
                    ? Math.min(100, data.getInt(STUCK_TICKS_TAG) + 5)
                    : Math.max(0, data.getInt(STUCK_TICKS_TAG) - 10);
            // Failed/finished paths count too; otherwise an unreachable victim never triggers rescue.
            data.putInt(STUCK_TICKS_TAG, stalled);
            rememberPosition(data, boss);
        }
        boolean escaped = boss.distanceToSqr(target) > 28.0D * 28.0D;
        boolean obstructed = lost >= 40;
        boolean stuck = data.getInt(STUCK_TICKS_TAG) >= 35;
        // Long-distance rescue belongs exclusively to the world-clock coordinator.
        if (!escaped && (obstructed || stuck) && now >= data.getLong(BLINK_READY_TAG)) {
            data.putLong(BLINK_READY_TAG, now + 60 + boss.getRandom().nextInt(31));
            if (blinkNear(level, boss, target, false)) {
                data.putInt(LOST_SIGHT_TAG, 0);
                data.putInt(STUCK_TICKS_TAG, 0);
                data.putLong(NEXT_PATH_TAG, now + 5);
                rememberPosition(data, boss);
                boss.setMovementState(State.HOLD);
                return;
            }
        }
        if (next == State.HOLD || next == State.IDLE) {
            boss.getNavigation().stop();
            return;
        }
        // Keep a path stable between decisions, even after a failed path request.
        if (next == previous && now < data.getLong(NEXT_PATH_TAG)) return;
        data.putLong(NEXT_PATH_TAG, now + (next == State.EVADE ? 8 : 10));

        Vec3 future = target.position().add(visible?lead(target, 2.0D):Vec3.ZERO);
        Vec3 radial = boss.position().subtract(future).multiply(1.0D, 0.0D, 1.0D);
        if (radial.horizontalDistanceSqr() < 0.0025D)
            radial = new Vec3(-target.getLookAngle().x, 0.0D, -target.getLookAngle().z);
        if (radial.horizontalDistanceSqr() < 0.0025D) radial = new Vec3(1, 0, 0);
        radial = radial.normalize();
        // Ring destinations stay between 5 and 6 blocks; no unbounded strafing impulse.
        double angle = next == State.EVADE ? 0.60D : next == State.ORBIT ? 0.32D : 0.0D;
        double[] offsets = {angle * side, -angle * side, 0.0D, 0.55D * side, -0.55D * side};
        for (double offset : offsets) {
            double cos = Math.cos(offset), sin = Math.sin(offset);
            double rx = radial.x * cos - radial.z * sin;
            double rz = radial.x * sin + radial.z * cos;
            double spacing=brain!=null&&(brain.intent()==LindverSkillSelectionRules.Intent.RAGE_PREPARE
                    ||brain.intent()==LindverSkillSelectionRules.Intent.ULTIMATE)?12:
                    brain!=null&&brain.intent()==LindverSkillSelectionRules.Intent.DISENGAGE?8:brain!=null?5:5.5;
            if(brain!=null)spacing=brain.opportunity.range(spacing);
            double x = future.x + rx * spacing;
            double z = future.z + rz * spacing;
            double y = findStandingY(level, boss, x, z, target.getY());
            if (!Double.isFinite(y)) continue;
            var path = boss.getNavigation().createPath(BlockPos.containing(x, y, z), 0);
            if (path == null || !path.canReach()) continue;
            double speed = next == State.EVADE ? 1.10D
                    : next == State.APPROACH && distance > 10.0D ? 1.04D : 0.72D;
            if (boss.getNavigation().moveTo(path, speed)) return;
        }
        // Stop a stale path instead of falling back to an unchecked cliff/liquid destination.
        boss.getNavigation().stop();
    }

    private static void rememberPosition(CompoundTag data, LindverEntity boss) {
        data.putDouble(LAST_X_TAG, boss.getX());
        data.putDouble(LAST_Y_TAG, boss.getY());
        data.putDouble(LAST_Z_TAG, boss.getZ());
    }

    /**
     * Deterministic collision-checked formation: behind, flanks, then front.
     * Emergency positioning deliberately permits occluded destinations; geometry still decides safety.
     */
    private static boolean emergencyTeleport(ServerLevel level,LindverEntity body,LivingEntity target){
        if(!isEnemy(level,body,target)||!body.isAlive()||body.isSummoning()||ShenronStunHandler.isStunned(body))return false;
        double angle=Math.atan2(body.getZ()-target.getZ(),body.getX()-target.getX());
        for(double radius:new double[]{6,8,10})for(int side=0;side<8;side++){
            double a=angle+side*Math.PI/4,x=target.getX()+Math.cos(a)*radius,z=target.getZ()+Math.sin(a)*radius;
            BlockPos column=BlockPos.containing(x,target.getY(),z);
            if(!level.hasChunkAt(column)||!level.isPositionEntityTicking(column))continue;
            double y=findStandingY(level,body,x,z,target.getY(),24);
            if(!Double.isFinite(y)){
                int ground=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,Mth.floor(x),Mth.floor(z));
                y=findStandingY(level,body,x,z,ground,3);
            }
            // Air arrivals require a real, fully supported safe landing below the entire footprint.
            // Never appear over void, lava, outside the border, or inside a wall/ceiling.
            if(!Double.isFinite(y)||y>target.getY()+5)continue;
            boolean air=target.getY()-y>5;
            double arrivalY=air?target.getY():y;
            AABB box=body.getBoundingBox().move(x-body.getX(),arrivalY-body.getY(),z-body.getZ());
            if(!com.bich.shenron.world.altar.AltarEncounter.fits(body,level,box)
                    ||box.minY<=level.getMinBuildHeight()+1||box.maxY>=level.getMaxBuildHeight()
                    ||!level.noCollision(body,box)||level.containsAnyLiquid(box))continue;
            boolean safe=true;
            for(BlockPos cell:BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))){
                if(!level.hasChunkAt(cell)||!level.getWorldBorder().isWithinBounds(cell)||isHazard(level,cell)){safe=false;break;}
            }
            if(!safe)continue;
            body.getNavigation().stop();body.setTarget(target);body.teleportTo(x,arrivalY,z);
            body.setDeltaMovement(Vec3.ZERO);body.setZza(0);body.setXxa(0);body.fallDistance=0;
            if(air){body.getPersistentData().putLong(HOVER_UNTIL,level.getGameTime()+40);body.setNoGravity(true);}
            else{body.getPersistentData().remove(HOVER_UNTIL);body.refreshMovementOwnership();}
            if (body.isPhaseFiveShadow()) {
                Vec3 at = body.position();
                SkillMomentPacket.instant(level, SkillMomentPacket.Kind.BOSS_ARRIVAL,
                        body.getId(), at, at, body.getBbHeight());
            } else level.sendParticles(ParticleTypes.PORTAL,x,arrivalY+1,z,18,.4,.8,.4,.09);
            aimAt(body,target,0,false);return true;
        }
        return false;
    }

    /** Combat/skill blink retains its original LOS and attack spacing rules. */
    public static boolean blinkNear(ServerLevel level, LindverEntity boss,
                                    LivingEntity target, boolean attackBlink) {
        return blinkNear(level, boss, target, attackBlink, true);
    }

    static boolean blinkNear(ServerLevel level, LindverEntity boss, LivingEntity target,
                             boolean attackBlink, boolean showBlink) {
        if (!isEnemy(level, boss, target) || !boss.isAlive()
                || (boss.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(boss)) || ShenronStunHandler.isStunned(boss)) return false;
        Vec3 look = target.getLookAngle();
        double baseAngle = adaptive(boss)?Math.atan2(boss.getZ()-target.getZ(),boss.getX()-target.getX())
                :Math.atan2(-look.z, -look.x);
        double[] angleOffsets = {0.0D, Math.PI / 4, -Math.PI / 4,
                Math.PI / 2, -Math.PI / 2, Math.PI * 3 / 4,
                -Math.PI * 3 / 4, Math.PI};
        double[] radii = attackBlink ? new double[]{3.3D, 4.0D, 4.5D}
                : new double[]{6.0D, 7.0D, 8.0D, 5.5D};
        Vec3 predicted = target.position().add(lead(target, attackBlink ? 1.5D : 2.0D));
        for (double radius : radii) {
            for (double offset : angleOffsets) {
                double angle = baseAngle + offset;
                double x = predicted.x + Math.cos(angle) * radius;
                double z = predicted.z + Math.sin(angle) * radius;
                double y = findStandingY(level, boss, x, z, target.getY());
                if (!Double.isFinite(y) && !attackBlink)
                    y = findStandingY(level, boss, x, z, target.getY(), 24);
                if(!Double.isFinite(y)&&!attackBlink&&level.hasChunkAt(BlockPos.containing(x,target.getY(),z))){
                    int ground=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,Mth.floor(x),Mth.floor(z));
                    y=findStandingY(level,boss,x,z,ground,3);
                }
                // No airborne fallback: ground pursuit never teleports over an abyss.
                if (!Double.isFinite(y)) continue;
                if (Math.hypot(x - target.getX(), z - target.getZ())
                        < (attackBlink ? 3.0D : 4.8D)) continue;
                if (y <= level.getMinBuildHeight() + 1
                        || y >= level.getMaxBuildHeight() - 3) continue;
                if(!attackBlink&&!level.isPositionEntityTicking(BlockPos.containing(x,y,z)))continue;
                Vec3 shift = new Vec3(x - boss.getX(), y - boss.getY(), z - boss.getZ());
                AABB box = boss.getBoundingBox().move(shift);
                if (!level.noCollision(boss, box)) continue;
                Vec3 eye = new Vec3(x, y + boss.getEyeHeight(), z);
                HitResult wall = level.clip(new ClipContext(eye, target.getEyePosition(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (wall.getType() != HitResult.Type.MISS) continue;

                Vec3 departure = boss.position();
                if (showBlink && !boss.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.PORTAL, boss.getX(),
                        boss.getY() + 1.0D, boss.getZ(),
                        attackBlink ? 20 : 16, 0.45D, 0.75D, 0.45D, 0.08D);
                boss.getNavigation().stop();
                boss.teleportTo(x, y, z);
                boss.setDeltaMovement(Vec3.ZERO);
                boss.setZza(0.0F);
                boss.setXxa(0.0F);
                boss.fallDistance = 0.0F;
                if (showBlink && boss.isPhaseFiveShadow() && boss.position().distanceToSqr(x, y, z) < .01) {
                    Vec3 arrival = boss.position();
                    SkillMomentPacket.instant(level, SkillMomentPacket.Kind.BOSS_DEPARTURE,
                            boss.getId(), arrival, departure, boss.getBbHeight());
                    SkillMomentPacket.instant(level, SkillMomentPacket.Kind.BOSS_ARRIVAL,
                            boss.getId(), departure, arrival, boss.getBbHeight());
                }
                if (showBlink && !boss.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.PORTAL, x, y + 1.0D, z,
                        attackBlink ? 26 : 18, 0.4D, 0.8D, 0.4D, 0.09D);
                if (showBlink && attackBlink) {
                    level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT,
                            SoundSource.HOSTILE, 0.85F, 1.2F);
                }
                aimAt(boss, target, 1.5D, true);
                return true;
            }
        }
        return false;
    }

    /** Prefer a solid floor when teleporting; do not embed the model in blocks. */
    private static double findStandingY(ServerLevel level, LindverEntity boss,
                                        double x, double z, double desiredY) {
        return findStandingY(level, boss, x, z, desiredY, 3);
    }

    private static double findStandingY(ServerLevel level, LindverEntity boss,
                                        double x, double z, double desiredY, int searchDown) {
        int highest = Mth.floor(Math.min(level.getMaxBuildHeight() - 3, desiredY + 2.0D));
        int lowest = Math.max(level.getMinBuildHeight() + 1, Mth.floor(desiredY - searchDown));
        for (int feetY = highest; feetY >= lowest; feetY--) {
            double standingY = feetY;
            AABB box = boss.getBoundingBox().move(x - boss.getX(),
                    standingY - boss.getY(), z - boss.getZ());
            if (!isSafeStandingBox(level, boss, box)) continue;
            return standingY;
        }
        return Double.NaN;
    }

    /** Shared with Phase 4 materialization and emergency void recovery. */
    public static boolean canStandAt(ServerLevel level, LindverEntity boss, Vec3 feet) {
        if (!Double.isFinite(feet.x) || !Double.isFinite(feet.y) || !Double.isFinite(feet.z))
            return false;
        AABB box = boss.getBoundingBox().move(feet.subtract(boss.position()));
        return box.minY >= level.getMinBuildHeight() + 1
                && box.maxY < level.getMaxBuildHeight()
                && isSafeStandingBox(level, boss, box);
    }

    /** Check the entire footprint, fluid/hazard clearance, loaded chunks and border. */
    private static boolean isSafeStandingBox(ServerLevel level, LindverEntity boss, AABB box) {
        if (!com.bich.shenron.world.altar.AltarEncounter.fits(boss, level, box)) return false;
        BlockPos min = BlockPos.containing(box.minX + 0.001D, box.minY - 0.05D, box.minZ + 0.001D);
        BlockPos max = BlockPos.containing(box.maxX - 0.001D, box.maxY, box.maxZ - 0.001D);
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                BlockPos floor = new BlockPos(x, min.getY(), z);
                if (!level.hasChunkAt(floor) || !level.getWorldBorder().isWithinBounds(floor)) return false;
                var support = level.getBlockState(floor);
                if (!support.isFaceSturdy(level, floor, Direction.UP) || isHazard(level, floor)) return false;
                for (int y = min.getY() + 1; y <= max.getY(); y++) {
                    if (isHazard(level, new BlockPos(x, y, z))) return false;
                }
            }
        }
        return level.noCollision(boss, box);
    }

    private static boolean isHazard(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return !state.getFluidState().isEmpty() || state.is(BlockTags.FIRE)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POWDER_SNOW);
    }

    /** Returns the same yaw used by Minecraft's body renderer and hit arc. */
    public static float aimAt(LindverEntity boss, LivingEntity target,
                              double leadTicks, boolean instant) {
        if(adaptive(boss))instant=false;
        Vec3 future = target.position().add(lead(target, leadTicks));
        double dx = future.x - boss.getX();
        double dz = future.z - boss.getZ();
        if (dx * dx + dz * dz < 0.0025D) return boss.getYRot();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        if (instant) {
            boss.setYRot(yaw);
            boss.setYHeadRot(yaw);
            boss.setYBodyRot(yaw);
            // Stop a one-frame visual snap from the old heading after a blink.
            boss.yRotO = yaw;
            boss.yHeadRotO = yaw;
            boss.yBodyRotO = yaw;
            return yaw;
        }
        float bodyYaw = Mth.approachDegrees(boss.getYRot(), yaw, 14.0F);
        boss.setYRot(bodyYaw);
        boss.setYBodyRot(Mth.approachDegrees(boss.yBodyRot, yaw, 12.0F));
        boss.setYHeadRot(Mth.approachDegrees(boss.getYHeadRot(), yaw, 20.0F));
        return bodyYaw;
    }

    private static Vec3 lead(LivingEntity target, double ticks) {
        Vec3 move = target.getDeltaMovement();
        if (!Double.isFinite(move.x) || !Double.isFinite(move.z)) return Vec3.ZERO;
        Vec3 horizontal = new Vec3(move.x * ticks, 0.0D, move.z * ticks);
        double lengthSq = horizontal.lengthSqr();
        return lengthSq > MAX_LEAD * MAX_LEAD
                ? horizontal.scale(MAX_LEAD / Math.sqrt(lengthSq)) : horizontal;
    }
    public static Vec3 boundedLead(LivingEntity target,double ticks){return lead(target,Math.min(2,ticks));}

    /** Closest-point hitbox range, instead of inaccurate entity-center range. */
    public static boolean inSpearArc(LindverEntity boss, LivingEntity enemy, float lockedYaw) {
        Vec3 origin = new Vec3(boss.getX(),
                boss.getY() + boss.getBbHeight() * 0.55D, boss.getZ());
        AABB bounds = enemy.getBoundingBox();
        double x = Mth.clamp(origin.x, bounds.minX, bounds.maxX);
        double y = Mth.clamp(origin.y, bounds.minY, bounds.maxY);
        double z = Mth.clamp(origin.z, bounds.minZ, bounds.maxZ);
        if (origin.distanceToSqr(x, y, z) > SPEAR_REACH * SPEAR_REACH) return false;
        double dx = x - origin.x;
        double dz = z - origin.z;
        if (dx * dx + dz * dz < 0.01D) {
            dx = enemy.getX() - boss.getX();
            dz = enemy.getZ() - boss.getZ();
        }
        if (dx * dx + dz * dz < 0.01D) return true;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return Math.abs(Mth.wrapDegrees(yaw - lockedYaw)) <= 75.0F;
    }
}
