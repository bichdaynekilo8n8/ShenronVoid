package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEffects;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.bich.shenron.entity.ai.ShenronTacticalRules;
import com.bich.shenron.registry.ModDamageTypes;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_ABOVE_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_BELOW_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_CORE_RADIUS;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_DAMAGE_INTERVAL;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_HALF_WIDTH;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_MAGIC_DAMAGE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_BLAST;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_INNER;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_MIDDLE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_MUZZLE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_RANGE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_SPEED;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.voidOrbRadius;

/**
 * Server-authoritative Phase 3 hazards and virtual projectiles.
 * Long-lived effects keep ticking independently from the combat Goal, so a
 * tornado or black hole does not disappear when Shenron starts another skill.
 */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronPhase3SkillSystem {
    private static final double TORNADO_FIELD_HALF_WIDTH = 18.0D;
    private static int nextProjectileVisualId;
    private static final double GIANT_ARROW_RANGE = 72.0D;
    private static final double AIR_SLASH_MAGIC_DAMAGE = 36.0D;
    private static final Map<ShenronBossEntity, List<Tornado>> TORNADOES =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, List<BlackHole>> BLACK_HOLES =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, List<VirtualProjectile>> PROJECTILES =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, List<VoidOrb>> VOID_ORBS =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, VoidOrbCharge> VOID_ORB_CHARGES = new WeakHashMap<>();
    private static final Map<ShenronBossEntity, Reflection> REFLECTIONS = new WeakHashMap<>();
    private static final ThreadLocal<AbsorptionHit> ABSORPTION_HIT = new ThreadLocal<>();
    private static final class Reflection {
        final int start, end;
        long soundTick = Long.MIN_VALUE;

        Reflection(int start, int duration) {
            this.start = start;
            end = start + duration;
        }
    }
    private static boolean reflectingDamage;
    private record Escape(UUID target,Vec3 start,Vec3 direction,long sampled) { }
    private static final Map<ShenronBossEntity,Escape> ESCAPES=new WeakHashMap<>();

    private static boolean sameFormation(ShenronBossEntity a,ShenronBossEntity b){
        if(a.level()!=b.level())return false;
        UUID first=a.isShadowClone()?a.getShadowOwnerUUID():a.getUUID();
        UUID second=b.isShadowClone()?b.getShadowOwnerUUID():b.getUUID();
        return first!=null&&first.equals(second);
    }
    private static int formationCount(ShenronBossEntity boss,Map<ShenronBossEntity,? extends List<?>> map){
        int count=0;
        for(var entry:map.entrySet())if(sameFormation(boss,entry.getKey()))count+=entry.getValue().size();
        return count;
    }
    public static int tacticalZones(ShenronBossEntity boss){return formationCount(boss,TORNADOES)
            +formationCount(boss,BLACK_HOLES)+formationCount(boss,VOID_ORBS);}
    public static boolean needsEscape(String skill){return skill.equals("TORNADO_FIELD")
            ||skill.equals("BLACK_HOLE")||skill.equals("VOID_ORB");}
    /** Formation-wide limits apply to autonomous Phase 3 only. */
    public static boolean tacticalCapacity(ShenronBossEntity boss,String skill){
        if(!boss.usesBattlefieldTactics())return true;
        int zones=tacticalZones(boss), projectiles=formationCount(boss,PROJECTILES)
                +ShenronPhase1ProjectileSystem.formationProjectileCount(boss);
        if(skill.equals("ULTIMATE")||boss.usesPhase5Tactics()&&ShenronPhase5Rules.ultimate(skill))return zones==0&&projectiles==0;
        if(boss.usesPhase5Tactics()&&(skill.equals("RANDOM_TELEPORT")||skill.equals("ABSOLUTE_COMMAND")
                ||skill.equals("REALITY_INVERSION")||skill.equals("TEMPORAL_DOMAIN")))return zones==0&&projectiles==0;
        if(ShenronTacticalRules.Phase3.controlSkill(skill)&&(zones>0||projectiles>0))return false;
        return switch(skill){
            case "TORNADO_FIELD" -> zones==0;
            case "BLACK_HOLE","VOID_ORB" -> zones==0;
            case "AIR_SLASH_BARRAGE" -> projectiles+AirSlashBarrageProfile.COUNT<=ShenronTacticalRules.Phase3.MAX_PROJECTILES;
            case "RADIAL_SLASH" -> projectiles+RadialSlashPacket.COUNT<=ShenronTacticalRules.Phase3.MAX_PROJECTILES;
            case "GIANT_ARROW" -> projectiles+1<=ShenronTacticalRules.Phase3.MAX_PROJECTILES;
            default -> true;
        };
    }
    /** Eight bounded swept-body probes, cached for ten ticks; no pathfinder or entity scan. */
    public static Vec3 prepareEscape(ShenronBossEntity boss,LivingEntity target,boolean refresh){
        if(!(boss.level() instanceof ServerLevel)||!boss.usesBattlefieldTactics()
                ||!boss.isValidCombatTarget(target)||ShenronStunHandler.isStunned(target))return null;
        Escape cached=ESCAPES.get(boss);
        if(!refresh&&cached!=null&&cached.target.equals(target.getUUID())
                &&boss.tickCount-cached.sampled<ShenronTacticalRules.Phase3.ROUTE_CACHE
                &&target.position().distanceToSqr(cached.start)<1)return cached.direction;
        Vec3 outward=target.position().subtract(boss.position()).multiply(1,0,1).normalize();
        if(outward.lengthSqr()<.01)outward=new Vec3(0,0,1);
        for(int i=0;i<8;i++){
            int turn=i==0?0:(i+1)/2*(i%2==1?1:-1);
            Vec3 direction=outward.yRot((float)(turn*Math.PI/4));
            if(clearEscape(boss,target,direction)){
                ESCAPES.put(boss,new Escape(target.getUUID(),target.position(),direction,boss.tickCount));return direction;
            }
        }
        ESCAPES.remove(boss);return null;
    }
    private static boolean clearEscape(ShenronBossEntity boss,LivingEntity target,Vec3 direction){
        ServerLevel level=(ServerLevel)boss.level();Vec3 start=target.position();
        boolean flying=target.isNoGravity()||target.isFallFlying()
                ||target instanceof Player player&&player.getAbilities().flying;
        var speedAttribute=target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if(speedAttribute==null)return false;
        double speed=speedAttribute.getValue()*2.15;
        if(boss.usesPhase5Tactics())speed*=com.bich.shenron.temporal.TemporalDominion.rate(target);
        if(target.isCrouching())speed*=.3;
        if(target.isUsingItem())speed*=.2;
        if(!Double.isFinite(speed)||speed<.07)return false;
        String active=com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.getActiveSkillName(boss);
        Vec3 proposed=boss.getPhase3AimPoint();
        double previous=proposed==null?0:start.distanceToSqr(proposed);
        for(double d=ShenronTacticalRules.Phase3.ROUTE_STEP;d<=ShenronTacticalRules.Phase3.ESCAPE_DISTANCE;d+=ShenronTacticalRules.Phase3.ROUTE_STEP){
            Vec3 at=start.add(direction.scale(d));BlockPos block=BlockPos.containing(at);
            AABB body=target.getBoundingBox().move(at.subtract(start));
            if(!ChunkAvailability.hasChunk(level, block)||!level.getWorldBorder().isWithinBounds(body)
                    ||!level.noCollision(target,body)||level.containsAnyLiquid(body))return false;
            if(!flying){
                BlockPos floor=BlockPos.containing(at.add(0,-.1,0));var state=level.getBlockState(floor);
                if(!state.isFaceSturdy(level,floor,net.minecraft.core.Direction.UP)
                        ||state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                        ||state.is(net.minecraft.world.level.block.Blocks.CACTUS))return false;
            }
            double arrival=d/speed;
            if(ShenronPhase1ProjectileSystem.threatensEscape(boss,body,arrival)
                    ||projectilesThreatenEscape(boss,body,arrival))return false;
            for(var entry:TORNADOES.entrySet())if(sameFormation(boss,entry.getKey()))
                for(Tornado hazard:entry.getValue())if(at.distanceToSqr(hazard.center)<25)return false;
            for(var entry:BLACK_HOLES.entrySet())if(sameFormation(boss,entry.getKey()))
                for(BlackHole hazard:entry.getValue())if(at.distanceToSqr(hazard.center)<81)return false;
            for(var entry:VOID_ORBS.entrySet())if(sameFormation(boss,entry.getKey()))
                for(VoidOrb hazard:entry.getValue())if(at.distanceToSqr(hazard.position)<49)return false;
            if(proposed!=null&&active.equals("BLACK_HOLE")){
                double distance=at.distanceToSqr(proposed);
                if(distance<previous||d/speed>120)return false;
                previous=distance;
            }
        }
        return true;
    }
    private static boolean projectilesThreatenEscape(ShenronBossEntity boss,AABB body,double arrival){
        for(var entry:PROJECTILES.entrySet())if(sameFormation(boss,entry.getKey())){
            for(VirtualProjectile projectile:entry.getValue()){
                var owner = entry.getKey();
                double delay = Math.max(0, projectile.startTick - owner.tickCount);
                if (projectile.castOwned) {
                    int age = com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.activeCastAge(owner, "AIR_SLASH_BARRAGE");
                    delay = projectile.launched ? 0
                            : Math.max(0, CastingSockets.barrageRelease(projectile.barrageSlot) - age) / owner.getCombatPlaybackRate();
                }
                if(arrival+1.5<delay)continue;
                double speed=projectile.speed(),flight=Math.max(0,arrival-delay);
                if(flight>projectile.remainingDistance/speed+1.5)continue;
                Vec3 from=projectile.position.add(projectile.direction.scale(Math.max(0,flight-1.5)*speed));
                Vec3 to=projectile.position.add(projectile.direction.scale((flight+1.5)*speed));
                AABB threat=body.inflate(projectile.kind==ProjectileKind.GIANT_ARROW?1.45:.95);
                if(threat.contains(from)||threat.clip(from,to).isPresent())return true;
            }
        }
        return false;
    }
    private static double projectileSpeed(ProjectileKind kind){return switch(kind){
        case AIR_SLASH -> 3.2D;case RADIAL_SLASH -> RadialSlashPacket.SPEED;case GIANT_ARROW -> 6D;
    };}
    private static Vec3 tacticalAim(ShenronBossEntity boss,LivingEntity target){
        return boss.getPhase3AimPoint()!=null?boss.getPhase3AimPoint():target.getEyePosition();
    }

    private enum ProjectileKind {
        AIR_SLASH,
        RADIAL_SLASH,
        GIANT_ARROW
    }

    private static final class Tornado {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private Vec3 center;
        private AABB area;
        private final int phase;
        private final double searchTop;
        private int remainingTicks = ShenronSilverTornadoEntity.DURATION_TICKS;
        // Store the visual's UUID, not the Entity: otherwise a weak owner map
        // can keep an entire ServerLevel strongly reachable through this value.
        private final UUID visualId;

        private Tornado(Vec3 center, ShenronBossEntity owner, ShenronSilverTornadoEntity visual) {
            moveBase(center);
            this.phase = owner.getCombatPhase();
            this.searchTop = owner.getY() + 2;
            this.visualId = visual.getUUID();
        }

        private void moveBase(Vec3 center) {
            this.center = center;
            this.area = new AABB(center.x - TORNADO_HALF_WIDTH, center.y - TORNADO_BELOW_BASE,
                    center.z - TORNADO_HALF_WIDTH, center.x + TORNADO_HALF_WIDTH,
                    center.y + TORNADO_ABOVE_BASE, center.z + TORNADO_HALF_WIDTH);
        }
    }

    private static final class BlackHole {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private final UUID visualId = UUID.randomUUID();
        private final Vec3 center;
        private final AABB pullArea;
        private final int phase;
        private int remainingTicks;
        private double visualRate;
        private final Set<UUID> capturedEntities = new HashSet<>();
        private double damageDealt;

        private BlackHole(Vec3 center, int phase, double rate) {
            this.center = center;
            this.pullArea = new AABB(center, center).inflate(ShenronPhase3HazardRules.BLACK_HOLE_PULL_RADIUS);
            this.phase = phase;
            this.remainingTicks = ShenronPhase3HazardRules.BLACK_HOLE_TICKS;
            this.visualRate = rate;
        }
    }

    private record RadialCast(int id, Vec3 origin, double offset) {}
    private record RadialRay(RadialCast cast, int slot) {}

    private static final class VirtualProjectile {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private Vec3 position;
        private Vec3 direction;
        private final int startTick;
        private final ProjectileKind kind;
        private final Set<Integer> hitEntities = new HashSet<>();
        private double remainingDistance;
        private final int barrageSlot, visualId;
        private Vec3[] barrageLanes;
        private Vec3 barrageAim;
        private long socketCastId;
        private final RadialRay radial;
        private long visualUpdate;
        private boolean launched;
        private boolean castOwned;

        private VirtualProjectile(Vec3 position, Vec3 direction, int startTick,
                                  ProjectileKind kind, double remainingDistance) {
            this(position, direction, startTick, kind, remainingDistance, -1, null);
        }

        private VirtualProjectile(RadialRay radial, int startTick) {
            this(radial.cast().origin(), RadialSlashPacket.heading(radial.cast().offset(), radial.slot()),
                    startTick, ProjectileKind.RADIAL_SLASH, RadialSlashPacket.RANGE, -1, radial);
        }

        private VirtualProjectile(Vec3 position, Vec3 direction, int startTick,
                                  ProjectileKind kind, double remainingDistance, int barrageSlot, RadialRay radial) {
            this.position = position;
            this.direction = direction.normalize();
            this.startTick = startTick;
            this.kind = kind;
            this.remainingDistance = remainingDistance;
            this.barrageSlot = barrageSlot;
            this.radial = radial;
            visualId = kind == ProjectileKind.RADIAL_SLASH ? 0 : ++nextProjectileVisualId;
            barrageLanes = barrageSlot < 0 ? null : AirSlashBarrageProfile.lanes(this.direction, barrageSlot);
        }

        private double speed() {
            return barrageSlot < 0 ? projectileSpeed(kind) : AirSlashBarrageProfile.speed(barrageSlot);
        }
    }

    private record VoidOrbCharge(UUID cast, Vec3 muzzle, Vec3 heading, double progress, long updated) {
        void send(ServerLevel level, ShenronBossEntity boss) {
            VoidOrbPacket.send(level, boss, cast, VoidOrbPacket.Stage.CHARGE, muzzle, muzzle, heading, progress);
        }
    }

    private static final class VoidOrb {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private final UUID cast;
        private Vec3 position;
        private final Vec3 direction;
        private final boolean muzzleBlocked;
        private double travelled;
        private int age;

        private VoidOrb(UUID cast, Vec3 position, Vec3 direction, boolean muzzleBlocked) {
            this.cast = cast;
            this.position = position;
            this.direction = direction;
            this.muzzleBlocked = muzzleBlocked;
        }
    }

    private ShenronPhase3SkillSystem() {
    }

    private static boolean hasCloneHazardSlot(ShenronBossEntity boss,
                                              Map<ShenronBossEntity, ? extends List<?>> hazards) {
        if (boss == null) return false;
        if (!boss.isPhase3Clone()) return true;
        UUID owner = boss.getShadowOwnerUUID();
        if (owner == null) return false;
        for (Map.Entry<ShenronBossEntity, ? extends List<?>> entry : hazards.entrySet()) {
            ShenronBossEntity source = entry.getKey();
            if (source != null && source.isAlive() && source.isPhase3Clone()
                    && owner.equals(source.getShadowOwnerUUID())
                    && !entry.getValue().isEmpty()) return false;
        }
        return true;
    }

    /** One active clone-owned tornado field and black hole per original boss. */
    public static boolean canSpawnCloneTornadoField(ShenronBossEntity boss) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        List<Tornado> existing = TORNADOES.get(boss);
        return hasCloneHazardSlot(boss, TORNADOES)
                && (existing == null || existing.isEmpty());
    }

    public static boolean canSpawnCloneBlackHole(ShenronBossEntity boss) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        List<BlackHole> existing = BLACK_HOLES.get(boss);
        return hasCloneHazardSlot(boss, BLACK_HOLES)
                && ShenronHazardCapacity.available(existing == null ? 0 : existing.size(),
                        ShenronHazardCapacity.BLACK_HOLES) > 0;
    }

    public static void spawnTornadoField(ShenronBossEntity boss) {
        if (!canCast(boss) || !canSpawnCloneTornadoField(boss)) return;
        ServerLevel level = (ServerLevel) boss.level();
        if (TORNADOES.containsKey(boss) || !tacticalCapacity(boss, "TORNADO_FIELD")) return;
        Vec3 target = null, escape = null;
        if (boss.usesBattlefieldTactics()) {
            LivingEntity victim = boss.getTarget();
            escape = prepareEscape(boss, victim, true);
            if (escape == null) return;
            target = victim.position();
        }

        double top = boss.getY() + 2;
        List<Vec3> centers = new ArrayList<>(ShenronHazardCapacity.TORNADOES);
        for (int attempt = 0; attempt < 128 && centers.size() < ShenronHazardCapacity.TORNADOES; attempt++) {
            double x = boss.getX() + (boss.getRandom().nextDouble() * 2 - 1) * TORNADO_FIELD_HALF_WIDTH;
            double z = boss.getZ() + (boss.getRandom().nextDouble() * 2 - 1) * TORNADO_FIELD_HALF_WIDTH;
            if (centers.stream().anyMatch(center -> Math.max(Math.abs(center.x - x), Math.abs(center.z - z))
                    < 2 * TORNADO_HALF_WIDTH)) continue;
            BlockPos column = BlockPos.containing(x, top, z);
            if (!ChunkAvailability.hasChunk(level, column) || !level.getWorldBorder().isWithinBounds(column)
                    || target != null && crossesTornadoEscape(x, z, target, escape)) continue;
            Vec3 base = tornadoGround(level, boss, x, z, top, level.getMinBuildHeight());
            if (base != null && AltarEncounter.affectsAt(boss, level, base.x, base.y, base.z)) centers.add(base);
        }
        if (centers.size() != ShenronHazardCapacity.TORNADOES) return;

        List<Tornado> list = new ArrayList<>(centers.size());
        for (Vec3 center : centers) {
            ShenronSilverTornadoEntity visual = ShenronSilverTornadoEntity.create(
                    level, boss, center.x, center.y, center.z);
            if (!level.addFreshEntity(AltarEncounter.inherit(boss, visual)) || !canCast(boss)) {
                visual.discard();
                for (Tornado tornado : list) discardVisual(boss, tornado);
                return;
            }
            list.add(new Tornado(center, boss, visual));
        }
        TORNADOES.put(boss, list);
        for (Vec3 center : centers) ArenaResonance.clusterImpact(boss, ArenaResonanceProfile.TORNADO_FIELD, center);
    }

    private static boolean crossesTornadoEscape(double x, double z, Vec3 target, Vec3 escape) {
        AABB footprint = new AABB(x, target.y, z, x, target.y, z)
                .inflate(TORNADO_HALF_WIDTH + .5, 1, TORNADO_HALF_WIDTH + .5);
        return footprint.contains(target)
                || footprint.clip(target, target.add(escape.scale(ShenronTacticalRules.Phase3.ESCAPE_DISTANCE))).isPresent();
    }

    /** Exact collision surface, including the top of a slab or layer. */
    private static Vec3 tornadoGround(ServerLevel level, Entity caster, double x, double z, double top, double bottom) {
        var hit = level.clip(new ClipContext(new Vec3(x, Math.min(level.getMaxBuildHeight(), top), z),
                new Vec3(x, bottom, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP && !hit.isInside()
                ? hit.getLocation() : null;
    }

    /** Re-loaded cosmetic entities must not outlive their server-side hazard. */
    public static boolean ownsTornadoVisual(ShenronBossEntity owner, UUID visualId) {
        List<Tornado> list = TORNADOES.get(owner);
        if (list == null || visualId == null) return false;
        for (Tornado tornado : list) if (visualId.equals(tornado.visualId)) return true;
        return false;
    }

    private static void discardVisual(ShenronBossEntity owner, Tornado tornado) {
        if (owner.level() instanceof ServerLevel level
                && level.getEntity(tornado.visualId) instanceof ShenronSilverTornadoEntity visual
                && !visual.isRemoved()) visual.discard();
    }

    public static Vec3 blackHoleCenter(LivingEntity target) {
        return target.position().add(0, target.getBbHeight() * 0.45D, 0);
    }

    public static void spawnBlackHole(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !canSpawnCloneBlackHole(boss)
                || !isValidTarget(boss, target) || target.level() != boss.level()
                || !tacticalCapacity(boss, "BLACK_HOLE")) return;
        ServerLevel level = (ServerLevel) boss.level();
        Vec3 center = blackHoleCenter(target);
        BlockPos block = BlockPos.containing(center);
        if (!ChunkAvailability.hasChunk(level, block) || !level.getWorldBorder().isWithinBounds(block)
                || !AltarEncounter.affectsAt(boss, level, center.x, center.y, center.z)) return;
        BlackHole hole = new BlackHole(center, boss.getCombatPhase(),
                TemporalDominion.rateAt(level, center.x, center.y, center.z));
        BLACK_HOLES.computeIfAbsent(boss, ignored -> new ArrayList<>()).add(hole);
        ArenaResonance.impact(boss, ArenaResonanceProfile.BLACK_HOLE, center);
        sendBlackHoleVisual(level, hole, hole.remainingTicks);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 1.2F, 0.52F);
    }

    public static void launchAirSlashBarrage(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !isValidTarget(boss, target)) return;
        List<VirtualProjectile> list =
                PROJECTILES.computeIfAbsent(boss, ignored -> new ArrayList<>());
        Vec3 origin = CastingSockets.shenron(boss, "air_slash_barrage", 8, CastingSockets.Socket.PALM_R).point();
        if(boss.usesBattlefieldTactics()&&!tacticalCapacity(boss,"AIR_SLASH_BARRAGE"))return;
        Vec3 baseDirection = tacticalAim(boss,target).subtract(origin);
        if (baseDirection.lengthSqr() < 0.001D) baseDirection = boss.getLookAngle();
        baseDirection = baseDirection.normalize();
        Vec3 aim = tacticalAim(boss, target);
        boolean castOwned = com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.activeCastAge(boss, "AIR_SLASH_BARRAGE") >= 0;
        for (int i = 0; i < AirSlashBarrageProfile.COUNT; i++) {
            var blade = new VirtualProjectile(origin, barrageDirection(baseDirection, i), boss.tickCount + CastingSockets.barrageRelease(i) - CastingSockets.barrageRelease(0),
                    ProjectileKind.AIR_SLASH, AirSlashBarrageProfile.RANGE, i, null);
            blade.castOwned = castOwned;
            blade.socketCastId = boss.socketCastId();
            blade.barrageAim = aim;
            list.add(blade);
        }
        ArenaResonance.impact(boss, ArenaResonanceProfile.AIR_SLASH_BARRAGE, origin.add(baseDirection.scale(2)));
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"AIR_SLASH_BARRAGE");
    }

    private static Vec3 barrageDirection(Vec3 forward, int slot) {
        double spread = (slot - 8.5D) * .0075D;
        return forward.yRot((float) -spread).normalize();
    }

    public static void cancelPendingBarrage(ShenronBossEntity boss) {
        var projectiles = PROJECTILES.get(boss);
        if (projectiles != null) projectiles.removeIf(p -> p.kind == ProjectileKind.AIR_SLASH && !p.launched);
    }

    public static void launchRadialSlashes(ShenronBossEntity boss) {
        if (!canCast(boss)) return;
        if(boss.usesBattlefieldTactics()&&!tacticalCapacity(boss,"RADIAL_SLASH"))return;
        List<VirtualProjectile> list =
                PROJECTILES.computeIfAbsent(boss, ignored -> new ArrayList<>());
        Vec3 origin = CastingSockets.shenron(boss, "radial_slash", 22, CastingSockets.Socket.BODY).point();
        var cast = new RadialCast(++nextProjectileVisualId, origin, boss.getRandom().nextDouble() * Math.TAU);
        for (int i = 0; i < RadialSlashPacket.COUNT; i++)
            list.add(new VirtualProjectile(new RadialRay(cast, i), boss.tickCount));
        if (boss.level() instanceof ServerLevel level)
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.HOSTILE, 1.45F, .64F);
        ArenaResonance.impact(boss, ArenaResonanceProfile.RADIAL_SLASH, origin);
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"RADIAL_SLASH");
    }

    public static void warnGiantArrow(ServerLevel level, ShenronBossEntity boss, Vec3 aim, int age) {
        Vec3 from = CastingSockets.shenron(boss, "giant_arrow", age, CastingSockets.Socket.PALM_L).point();
        Vec3 heading = aim.subtract(from).normalize();
        if (heading.lengthSqr() < .5) return;
        Vec3 limit = from.add(heading.scale(Math.min(GIANT_ARROW_RANGE, from.distanceTo(aim))));
        var wall = level.clip(new ClipContext(from, limit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        boolean blocked = wall.getType() == HitResult.Type.BLOCK;
        GiantArrowPacket.send(level, boss, 0, GiantArrowPacket.Cue.AIM, from,
                blocked ? wall.getLocation() : limit, heading, 0, blocked ? wall.getDirection() : null);
    }

    public static void launchGiantArrow(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !isValidTarget(boss, target)) return;
        Vec3 origin = CastingSockets.shenron(boss, "giant_arrow", CastingSockets.ARROW_RELEASE, CastingSockets.Socket.PALM_L).point();
        Vec3 predicted = target.getEyePosition().add(target.getDeltaMovement().scale(3.0D));
        if(boss.usesBattlefieldTactics()){
            if(!boss.hasLineOfSight(target)||!tacticalCapacity(boss,"GIANT_ARROW"))return;
            predicted=tacticalAim(boss,target);
        }
        Vec3 direction = predicted.subtract(origin);
        if (direction.lengthSqr() < 0.001D) direction = boss.getLookAngle();
        if (!(boss.level() instanceof ServerLevel level)) return;
        Vec3 chest = CastingSockets.shenron(boss, "giant_arrow", CastingSockets.ARROW_RELEASE, CastingSockets.Socket.CHEST).point();
        if (!voidOrbChunksLoaded(level, chest, origin)
                || voidOrbWall(level, boss, chest, origin).getType() == HitResult.Type.BLOCK) return;
        CastingDebug.trace(boss, origin, origin.add(direction.normalize()), 0);
        PROJECTILES.computeIfAbsent(boss, ignored -> new ArrayList<>())
                .add(new VirtualProjectile(origin, direction, boss.tickCount,
                        ProjectileKind.GIANT_ARROW, GIANT_ARROW_RANGE));
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"GIANT_ARROW");
    }

    public static void chargeVoidOrb(ShenronBossEntity boss, LivingEntity target, double progress) {
        if (!(boss.level() instanceof ServerLevel level) || !canCast(boss) || !isValidTarget(boss, target)) return;
        double tick = progress * CastingSockets.ORB_RELEASE;
        Vec3 muzzle = CastingSockets.shenron(boss, "void_orb", tick, CastingSockets.Socket.DUAL_CAST).point();
        Vec3 heading = voidOrbHeading(boss, target, muzzle);
        var previous = VOID_ORB_CHARGES.get(boss);
        var charge = new VoidOrbCharge(previous == null ? UUID.randomUUID() : previous.cast,
                muzzle, heading, progress, level.getGameTime());
        VOID_ORB_CHARGES.put(boss, charge);
        charge.send(level, boss);
    }

    public static void cancelVoidOrbCharge(ShenronBossEntity boss) {
        var charge = VOID_ORB_CHARGES.remove(boss);
        if (charge != null && boss.level() instanceof ServerLevel level)
            cancelVoidOrb(level, boss, charge.cast, charge.muzzle);
    }

    /** Skill 17: an expanding sphere with a fixed launch heading. */
    public static void launchVoidOrb(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !(boss.level() instanceof ServerLevel level) || !isValidTarget(boss, target)) return;
        if(boss.usesBattlefieldTactics()&&(!tacticalCapacity(boss,"VOID_ORB")||prepareEscape(boss,target,true)==null))return;
        Vec3 start = CastingSockets.shenron(boss, "void_orb", CastingSockets.ORB_RELEASE, CastingSockets.Socket.DUAL_CAST).point();
        Vec3 direction = voidOrbHeading(boss, target, start);
        if(boss.usesBattlefieldTactics()){
            Vec3 escape=prepareEscape(boss,target,true),origin=start,segment=direction.scale(24);
            if(escape==null||boss.getPhase3AimPoint()==null)return;
            for(double d=0;d<=ShenronTacticalRules.Phase3.ESCAPE_DISTANCE;d+=ShenronTacticalRules.Phase3.ROUTE_STEP){
                Vec3 point=target.position().add(escape.scale(d));
                double t=net.minecraft.util.Mth.clamp(point.subtract(origin).dot(segment)/segment.lengthSqr(),0,1);
                if(point.distanceToSqr(origin.add(segment.scale(t)))<ShenronTacticalRules.Phase3.ORB_ESCAPE_MARGIN
                        *ShenronTacticalRules.Phase3.ORB_ESCAPE_MARGIN)return;
            }
        }
        Vec3 eye = CastingSockets.shenron(boss, "void_orb", CastingSockets.ORB_RELEASE, CastingSockets.Socket.CHEST).point();
        if (!voidOrbChunksLoaded(level, eye, start)) return;
        var wall = voidOrbWall(level, boss, eye, start);
        boolean blocked = wall.getType() == HitResult.Type.BLOCK;
        if (blocked) start = wall.getLocation();
        var charge = VOID_ORB_CHARGES.remove(boss);
        var orb = new VoidOrb(charge == null ? UUID.randomUUID() : charge.cast, start, direction, blocked);
        VOID_ORBS.computeIfAbsent(boss, ignored -> new ArrayList<>()).add(orb);
        CastingDebug.trace(boss, start, start.add(direction), voidOrbRadius(0));
        if (!blocked) syncVoidOrb(level, boss, orb, VoidOrbPacket.Stage.FLIGHT, start);
    }

    private static Vec3 voidOrbHeading(ShenronBossEntity boss, LivingEntity target, Vec3 origin) {
        Vec3 direction = tacticalAim(boss, target).subtract(origin);
        return (direction.lengthSqr() < .0001D ? boss.getLookAngle() : direction).normalize();
    }

    private static boolean voidOrbChunksLoaded(ServerLevel level, Vec3 from, Vec3 to) {
        AABB box = new AABB(from, to);
        return ChunkAvailability.hasChunks(level, BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    private static BlockHitResult voidOrbWall(ServerLevel level, ShenronBossEntity boss, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
    }

    private static void syncVoidOrb(ServerLevel level, ShenronBossEntity boss, VoidOrb orb,
                                    VoidOrbPacket.Stage stage, Vec3 from) {
        VoidOrbPacket.send(level, boss, orb.cast, stage, from, orb.position, orb.direction, orb.travelled);
    }

    private static void cancelVoidOrb(ServerLevel level, ShenronBossEntity boss, UUID cast, Vec3 position) {
        VoidOrbPacket.send(level, boss, cast, VoidOrbPacket.Stage.CANCEL, position, position, Vec3.ZERO, 0);
    }

    public static void warnReflection(ShenronBossEntity boss, int ticks) {
        if (boss.level() instanceof ServerLevel level && !REFLECTIONS.containsKey(boss))
            ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.WINDUP, 0, ticks, null);
    }

    public static void stopReflectionWarning(ShenronBossEntity boss) {
        if (boss.level() instanceof ServerLevel level && !REFLECTIONS.containsKey(boss))
            ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.END, 0, 0, null);
    }

    public static void startReflection(ShenronBossEntity boss, int ticks) {
        if (canCast(boss) && ticks > 0) {
            REFLECTIONS.put(boss, new Reflection(boss.tickCount, ticks));
            if (boss.level() instanceof ServerLevel level) {
                ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.ACTIVE, 0, ticks, null);
                level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.BEACON_POWER_SELECT,
                        SoundSource.HOSTILE, .85F, .76F);
            }
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"REFLECT_SHIELD");
        }
    }

    /**
     * Returns true when the incoming hit must be canceled. Reflection protects
     * Shenron even when the source has no living owner.
     */
    public static boolean tryReflectDamage(ShenronBossEntity boss,
                                           DamageSource source, float incomingDamage) {
        Reflection reflection = REFLECTIONS.get(boss);
        if (reflection == null || boss.tickCount >= reflection.end || reflectingDamage
                || !Float.isFinite(incomingDamage) || incomingDamage <= 0.0F) {
            return false;
        }

        LivingEntity attacker = null;
        if (source.getEntity() instanceof LivingEntity livingOwner) {
            attacker = livingOwner;
        } else if (source.getDirectEntity() instanceof LivingEntity livingDirect) {
            attacker = livingDirect;
        }
        var strike = ReflectShieldGeometry.strike(ReflectShieldGeometry.surface(boss, boss.position()), source);
        Vec3 returned = Vec3.ZERO;
        if (attacker != null && attacker.isAlive() && attacker != boss
                && !boss.isAlliedTo(attacker) && !attacker.isAlliedTo(boss)) {
            double reflected = incomingDamage * 3.0D;
            Vec3 endpoint = attacker.getBoundingBox().getCenter();
            reflectingDamage = true;
            try {
                attacker.invulnerableTime = 0;
                LivingEntity recipient = attacker;
                DamageSource reflectionSource = boss.damageSources().source(DamageTypes.MAGIC, boss);
                if (ShenronCombatDamage.exactBudget(reflectionSource, () -> recipient.hurt(reflectionSource,
                        safeFloat(reflected)))) {
                    returned = endpoint.subtract(strike.point());
                    com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedTacticalHit(boss,"REFLECT_SHIELD",recipient);
                }
            } finally {
                reflectingDamage = false;
            }
        }
        if (boss.level() instanceof ServerLevel level && REFLECTIONS.get(boss) == reflection) {
            ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.HIT,
                    boss.tickCount - reflection.start, reflection.end - boss.tickCount,
                    new ReflectShieldPacket.Hit(strike.direction(), strike.point(), returned));
            if (reflection.soundTick != level.getGameTime()) {
                reflection.soundTick = level.getGameTime();
                Vec3 at = strike.point();
                level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK,
                        SoundSource.HOSTILE, .75F, returned.lengthSqr() > 0 ? 1.36F : .88F);
            }
        }
        return true;
    }

    private static final double BEAM_RANGE = 36.0D;

    public static void chargeBeam(ShenronBossEntity boss, LivingEntity target, int cast, int remaining, BeamVisual visual) {
        if (!canCast(boss) || !isValidTarget(boss, target)
                || !(boss.level() instanceof ServerLevel level)) return;
        Vec3 start = CastingSockets.shenron(boss, "phase3_beam", Phase3BeamPacket.DURATION - remaining,
                CastingSockets.Socket.DUAL_CAST).point();
        BlockHitResult warning = traceBeam(level, boss, target, start, remaining);
        visual.offer(level, beamPacket(level, boss, cast, remaining, start, warning.getLocation(), null, null));
        if (remaining == Phase3BeamPacket.DURATION) {
            level.playSound(null, start.x, start.y, start.z,
                    SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.1F, 0.66F);
        }
    }

    public static void cancelBeam(ShenronBossEntity boss, int cast) {
        if (boss.level() instanceof ServerLevel level) {
            Vec3 eye = boss.getEyePosition();
            sendBeam(level, beamPacket(level, boss, cast, Phase3BeamPacket.CANCELLED, eye, eye, null, null));
        }
    }

    public static void fireBeam(ShenronBossEntity boss, LivingEntity target) {
        var visual = new BeamVisual();
        fireBeam(boss, target, boss.tickCount, Phase3BeamPacket.FIRE_TICKS, visual);
        if (boss.level() instanceof ServerLevel level) visual.flush(level);
    }

    public static void fireBeam(ShenronBossEntity boss, LivingEntity target, int cast, int remaining, BeamVisual visual) {
        if (!canCast(boss) || !isValidTarget(boss, target)
                || !(boss.level() instanceof ServerLevel level)) return;
        Vec3 start = CastingSockets.shenron(boss, "phase3_beam", Phase3BeamPacket.DURATION - remaining,
                CastingSockets.Socket.DUAL_CAST).point();
        BlockHitResult wall = traceBeam(level, boss, target, start, remaining);
        Vec3 end = wall.getLocation();
        if (remaining % 4 == 0) CastingDebug.trace(boss, start, end, Phase3BeamPacket.RADIUS);
        Direction face = wall.getType() == HitResult.Type.BLOCK ? wall.getDirection() : null;

        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"PHASE3_BEAM");
        Vec3 firstTarget = null;
        double nearest = Double.POSITIVE_INFINITY;
        var victims = start.distanceToSqr(end) < 1e-8 ? List.<LivingEntity>of()
                : level.getEntitiesOfClass(LivingEntity.class, segmentBox(start, end, Phase3BeamPacket.RADIUS),
                        entity -> isValidTarget(boss, entity));
        for (LivingEntity victim : victims) {
            if (!canCast(boss)) return;
            AABB bounds = victim.getBoundingBox().inflate(Phase3BeamPacket.RADIUS);
            Vec3 contact = bounds.contains(start) ? start : bounds.clip(start, end).orElse(null);
            if (contact == null || level.clip(new ClipContext(start, victim.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.BLOCK) continue;
            double distance = start.distanceToSqr(contact);
            if (distance < nearest) {
                firstTarget = contact;
                nearest = distance;
            }
            double raw = (2.0D + victim.getHealth() * 0.02D) * damageScale(boss);
            victim.invulnerableTime = 0;
            if(victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss), safeFloat(raw))&&boss.usesPhase5Tactics())
                com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss,"PHASE3_BEAM",victim);
        }
        if (!canCast(boss)) return;
        // The native attack pierces eligible targets. Its terminal plane is the block raycast.
        visual.offer(level, beamPacket(level, boss, cast, remaining, start, end, face, firstTarget));
        if (remaining == Phase3BeamPacket.FIRE_TICKS) {
            level.playSound(null, start.x, start.y, start.z,
                    SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.6F, 0.72F);
        }
        Vec3 contact = firstTarget != null ? firstTarget : face != null ? end : null;
        if (contact != null && (remaining == Phase3BeamPacket.FIRE_TICKS || remaining % 8 == 0)) {
            level.playSound(null, contact.x, contact.y, contact.z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 0.82F, 0.68F);
        }
    }

    private static BlockHitResult traceBeam(ServerLevel level, ShenronBossEntity boss, LivingEntity target,
                                          Vec3 start, int remaining) {
        Vec3 chest = CastingSockets.shenron(boss, "phase3_beam", Phase3BeamPacket.DURATION - remaining,
                CastingSockets.Socket.CHEST).point();
        if (voidOrbChunksLoaded(level, chest, start)) {
            var muzzleWall = voidOrbWall(level, boss, chest, start);
            if (muzzleWall.getType() == HitResult.Type.BLOCK)
                return new BlockHitResult(start, muzzleWall.getDirection(), muzzleWall.getBlockPos(), muzzleWall.isInside());
        } else return BlockHitResult.miss(start, Direction.UP, BlockPos.containing(start));
        Vec3 aim = tacticalAim(boss, target).subtract(start);
        Vec3 direction = (aim.lengthSqr() < 0.001D ? boss.getLookAngle() : aim).normalize();
        double loadedRange = beamLoadedRange(start, direction, (x, z) -> level.getChunkSource().hasChunk(x, z));
        if (loadedRange == 0)
            return BlockHitResult.miss(start, Direction.getNearest(direction.x, direction.y, direction.z), BlockPos.containing(start));
        return level.clip(new ClipContext(start, start.add(direction.scale(loadedRange)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
    }

    static double beamLoadedRange(Vec3 start, Vec3 direction, java.util.function.BiPredicate<Integer, Integer> loaded) {
        int x = Mth.floor(start.x / 16), z = Mth.floor(start.z / 16);
        int stepX = (int) Math.signum(direction.x), stepZ = (int) Math.signum(direction.z);
        double strideX = stepX == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(direction.x);
        double strideZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(direction.z);
        double nextX = stepX == 0 ? strideX : ((x + (stepX > 0 ? 1 : 0)) * 16 - start.x) / direction.x;
        double nextZ = stepZ == 0 ? strideZ : ((z + (stepZ > 0 ? 1 : 0)) * 16 - start.z) / direction.z;
        if (!loaded.test(x, z)) return 0;
        while (Math.min(nextX, nextZ) <= BEAM_RANGE) {
            double crossing = Math.min(nextX, nextZ);
            // Vanilla's block traversal can visit either neighboring chunk at a shared corner.
            if (nextX == nextZ && (!loaded.test(x + stepX, z) || !loaded.test(x, z + stepZ)))
                return Math.max(0, crossing - 1.0e-4);
            if (nextX == crossing) { x += stepX; nextX += strideX; }
            if (nextZ == crossing) { z += stepZ; nextZ += strideZ; }
            if (!loaded.test(x, z)) return Math.max(0, crossing - 1.0e-4);
        }
        return BEAM_RANGE;
    }

    private static Phase3BeamPacket beamPacket(ServerLevel level, ShenronBossEntity boss, int cast, int remaining,
                                                Vec3 start, Vec3 end, Direction wall, Vec3 firstTarget) {
        return new Phase3BeamPacket(level.dimension().location(), boss.getId(), cast, remaining,
                (int) boss.getCombatPlaybackRate(), start, end, wall, firstTarget);
    }

    private static void sendBeam(ServerLevel level, Phase3BeamPacket packet) {
        Vec3 midpoint = packet.origin().lerp(packet.end(), 0.5);
        double view = Phase3BeamPacket.VIEW_RADIUS + (packet.remaining() == Phase3BeamPacket.CANCELLED ? BEAM_RANGE : 0);
        PacketDistributor.sendToPlayersNear(level, null, midpoint.x, midpoint.y, midpoint.z, view,
                packet);
    }

    /** Combines repeated receipts for the same ray, while retaining release and distinct contacts. */
    public static final class BeamVisual {
        private Phase3BeamPacket pending;

        private void offer(ServerLevel level, Phase3BeamPacket next) {
            if (pending != null && pending.firing() && (pending.remaining() == Phase3BeamPacket.FIRE_TICKS
                    || pending.remaining() % 8 == 0 || pending.wall() != next.wall()
                    || !java.util.Objects.equals(pending.firstTarget(), next.firstTarget()))) flush(level);
            pending = next;
        }

        public void flush(ServerLevel level) {
            if (pending != null) sendBeam(level, pending);
            pending = null;
        }

        public void clear() { pending = null; }
    }

    public static void punishAbsorption(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !(boss.level() instanceof ServerLevel) || !isValidTarget(boss, target)) return;
        float absorption = target.getAbsorptionAmount();
        if (!Float.isFinite(absorption) || absorption <= 0.0F) return;
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"ABSORPTION_PUNISH");
        target.invulnerableTime = 0;
        var source = boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss);
        var previous = ABSORPTION_HIT.get();
        ABSORPTION_HIT.set(new AbsorptionHit(source, target));
        try {
            target.hurt(source, safeFloat(absorption * damageScale(boss)));
        } finally {
            if (previous == null) ABSORPTION_HIT.remove();
            else ABSORPTION_HIT.set(previous);
        }
    }

    private static final class AbsorptionHit {
        final DamageSource source;
        final LivingEntity target;
        final float before;
        final AABB bounds;
        boolean resolved;

        AbsorptionHit(DamageSource source, LivingEntity target) {
            this.source = source;
            this.target = target;
            before = target.getAbsorptionAmount();
            bounds = target.getBoundingBox();
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void onAbsorptionPunishApplied(LivingDamageEvent.Post event) {
        if (!event.getSource().is(ModDamageTypes.SHENRON_VOID)
                || !(event.getSource().getEntity() instanceof ShenronBossEntity boss)
                || !(event.getEntity().level() instanceof ServerLevel level)) return;
        var hit = ABSORPTION_HIT.get();
        if (hit == null || hit.resolved || hit.source != event.getSource() || hit.target != event.getEntity()) return;
        hit.resolved = true;
        // This runs after the absorption write and before hurt can replenish absorption via a Totem.
        float removed = hit.before - hit.target.getAbsorptionAmount();
        if (Float.isFinite(removed) && removed > 0.0F) {
            AbsorptionPunishPacket.send(level, boss, hit.bounds, removed);
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedTacticalHit(boss,"ABSORPTION_PUNISH",hit.target);
        }
    }

    @SubscribeEvent
    public static void afterBossTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ShenronBossEntity boss)
                || !(boss.level() instanceof ServerLevel level)) return;
        if (!boss.isAlive() || !boss.hasAdvancedCombatSkills() || boss.isCombatSuppressed()) {
            clearBoss(boss);
            return;
        }
        Reflection reflection = REFLECTIONS.get(boss);
        if (reflection != null && boss.tickCount >= reflection.end) {
            REFLECTIONS.remove(boss);
            ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.END, 0, 0, null);
        }
    }

    @SubscribeEvent
    public static void worldTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!VOID_ORB_CHARGES.isEmpty() && level.getGameTime() % VoidOrbPacket.IDLE_SYNC == 0) {
            // A stopped temporal clock preserves the last charge work on the client.
            for (var entry : VOID_ORB_CHARGES.entrySet()) {
                var boss = entry.getKey();
                var charge = entry.getValue();
                if (boss.level() == level && level.getGameTime() - charge.updated >= VoidOrbPacket.IDLE_SYNC)
                    charge.send(level, boss);
            }
        }
        if (!REFLECTIONS.isEmpty() && level.getGameTime() % 8 == 0) {
            // World ticks also reach fields whose owner's clock is currently frozen.
            for (var entry : REFLECTIONS.entrySet()) {
                var boss = entry.getKey();
                var reflection = entry.getValue();
                if (boss.level() == level && boss.tickCount < reflection.end)
                    ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.ACTIVE,
                            boss.tickCount - reflection.start, reflection.end - boss.tickCount, null);
            }
        }
        Set<ShenronBossEntity> owners = new HashSet<>();
        owners.addAll(TORNADOES.keySet()); owners.addAll(BLACK_HOLES.keySet());
        owners.addAll(PROJECTILES.keySet()); owners.addAll(VOID_ORBS.keySet());
        for (ShenronBossEntity boss : owners) {
            if (boss.level() != level) continue;
            if (!boss.isAlive() || boss.isRemoved() || !boss.hasAdvancedCombatSkills()
                    || boss.isCombatSuppressed()) { clearBoss(boss); continue; }
            tickTornadoes(level, boss); tickBlackHoles(level, boss);
            tickProjectiles(level, boss); tickVoidOrbs(level, boss);
        }
    }

    private static void tickTornadoes(ServerLevel level, ShenronBossEntity boss) {
        List<Tornado> list = TORNADOES.get(boss);
        if (list == null) return;
        Iterator<Tornado> iterator = list.iterator();
        while (iterator.hasNext()) {
            Tornado tornado = iterator.next();
            if (boss.getCombatPhase() != tornado.phase || !ChunkAvailability.hasChunk(level, BlockPos.containing(tornado.center))) {
                discardVisual(boss, tornado);
                iterator.remove();
                continue;
            }
            if (!(level.getEntity(tornado.visualId) instanceof ShenronSilverTornadoEntity visual) || visual.isRemoved()) {
                iterator.remove();
                continue;
            }
            Vec3 center = tornado.center;
            Vec3 ground = tornadoGround(level, visual, center.x, center.z, center.y + .6, center.y - .06);
            if (ground == null) ground = tornadoGround(level, visual, center.x, center.z,
                    Math.max(tornado.searchTop, center.y + 2), level.getMinBuildHeight());
            if (ground == null || !AltarEncounter.affectsAt(boss, level, ground.x, ground.y, ground.z)) {
                visual.discard();
                iterator.remove();
                continue;
            }
            if (!ground.equals(center)) {
                center = ground;
                tornado.moveBase(center);
                visual.setPos(center);
                visual.hasImpulse = true;
            }
            double rate = TemporalDominion.rateAt(level, center.x, center.y, center.z);
            boolean advanced = tornado.clock.advance(rate);
            if (advanced) tornado.remainingTicks--;
            boolean pulse = advanced && tornado.remainingTicks % TORNADO_DAMAGE_INTERVAL == 0;
            visual.syncClock(ShenronSilverTornadoEntity.DURATION_TICKS - tornado.remainingTicks, rate, pulse);
            if (!advanced) continue;

            for (LivingEntity victim : level.getEntitiesOfClass(
                    LivingEntity.class, tornado.area, entity -> isValidTarget(boss, entity))) {
                if (!canCast(boss)) return;
                AABB body = victim.getBoundingBox();
                Vec3 chest = body.getCenter();
                Vec3 axis = new Vec3(center.x, Math.clamp(chest.y, center.y + 0.05, center.y + TORNADO_ABOVE_BASE), center.z);
                // A solid collider shields the victim from the wind and its magic pulse.
                if (level.clip(new ClipContext(chest, axis, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, victim)).getType() != HitResult.Type.MISS) continue;
                Vec3 pull = center.subtract(victim.position());
                Vec3 horizontal = new Vec3(pull.x, 0.0D, pull.z);
                if (horizontal.lengthSqr() > 0.04D) {
                    Vec3 impulse = horizontal.normalize().scale(0.055D).add(0, 0.035D, 0);
                    Vec3 clearImpulse = Entity.collideBoundingBox(victim, impulse, body, level, List.of());
                    if (clearImpulse.lengthSqr() > 1.0e-10) {
                        victim.addDeltaMovement(clearImpulse);
                        victim.hurtMarked = true;
                    }
                }
                double coreDistance = AbyssVortexRules.horizontalDistanceSqr(center.x, center.z,
                        body.minX, body.maxX, body.minZ, body.maxZ);
                if (coreDistance <= TORNADO_CORE_RADIUS * TORNADO_CORE_RADIUS) {
                    AltarEffects.apply(boss, victim, new net.minecraft.world.effect.MobEffectInstance(
                            net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, AbyssVortexRules.EFFECT_DURATION, 0));
                    ShenronAbyssVortex.applyVortex(level, victim, boss);
                }
                if (pulse) {
                    ShenronCombatDamage.applyExactComponent(victim,
                            boss.damageSources().source(DamageTypes.MAGIC, boss), TORNADO_MAGIC_DAMAGE);
                }
                if (TORNADOES.get(boss) != list) return;
            }
            if (tornado.remainingTicks == 0) {
                visual.discard();
                iterator.remove();
            }
        }
        if (list.isEmpty()) TORNADOES.remove(boss);
    }

    private static void tickBlackHoles(ServerLevel level, ShenronBossEntity boss) {
        List<BlackHole> list = BLACK_HOLES.get(boss);
        if (list == null) return;
        Iterator<BlackHole> iterator = list.iterator();
        while (iterator.hasNext()) {
            BlackHole hole = iterator.next();
            if (hole.phase != boss.getCombatPhase() || !ChunkAvailability.hasChunk(level, BlockPos.containing(hole.center))) {
                iterator.remove();
                sendBlackHoleVisual(level, hole, BlackHoleVisualPacket.CANCELLED);
                continue;
            }
            double rate = TemporalDominion.rateAt(level, hole.center.x, hole.center.y, hole.center.z);
            boolean advances = hole.clock.advance(rate);
            // A slow-motion ramp changes rate every tick. Send small corrections on cadence.
            boolean sync = Math.abs(rate - hole.visualRate) >= 0.125D || (rate == 0) != (hole.visualRate == 0)
                    || level.getGameTime() % BlackHoleVisualPacket.SYNC_INTERVAL == 0;
            if (!advances) {
                if (sync) syncBlackHoleVisual(level, hole, rate);
                continue;
            }
            hole.remainingTicks--;
            DamageSource magic = boss.damageSources().source(DamageTypes.MAGIC, boss);
            DamageSource voidDamage = boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss);
            for (Entity entity : level.getEntities(boss, hole.pullArea, other -> canCapture(boss, other))) {
                if (!canCast(boss)) return;
                Vec3 motion = entity.getDeltaMovement();
                hole.capturedEntities.add(entity.getUUID());
                if (entity instanceof LivingEntity victim) {
                    double before = (double) victim.getHealth() + victim.getAbsorptionAmount();
                    ShenronCombatDamage.applyExactComponent(victim, magic, ShenronPhase3HazardRules.BLACK_HOLE_MAGIC_PER_TICK);
                    if (BLACK_HOLES.get(boss) != list || boss.getCombatPhase() != hole.phase || !canCast(boss)) return;
                    if (isValidTarget(boss, victim))
                        ShenronCombatDamage.applyExactComponent(victim, voidDamage, ShenronPhase3HazardRules.BLACK_HOLE_VOID_PER_TICK);
                    // Count damage that actually landed on HP or absorption.
                    hole.damageDealt += Math.max(0, before - victim.getHealth() - victim.getAbsorptionAmount());
                }
                if (BLACK_HOLES.get(boss) != list || boss.getCombatPhase() != hole.phase || !canCast(boss)) return;
                if (!entity.isAlive()) continue;
                // The drain's damage reactions must not push a captured victim out of the pull.
                Vec3 delta = hole.center.subtract(entity.getBoundingBox().getCenter());
                double distance = Math.max(0.35D, delta.length());
                Vec3 pull = delta.scale(Math.min(0.42D, 0.15D + 0.55D / distance) / distance);
                entity.setDeltaMovement(motion.scale(0.62D).add(pull));
                entity.hasImpulse = true;
                if (entity instanceof LivingEntity) entity.hurtMarked = true;
            }
            if (hole.remainingTicks == 0) {
                iterator.remove();
                if (list.isEmpty()) BLACK_HOLES.remove(boss);
                explodeBlackHole(level, boss, hole);
                if (BLACK_HOLES.get(boss) != list) return;
                continue;
            }
            if (hole.remainingTicks == ShenronPhase3HazardRules.BLACK_HOLE_COLLAPSE_TICKS) {
                level.playSound(null, hole.center.x, hole.center.y, hole.center.z,
                        SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 0.65F, 0.75F);
                sync = true;
            }
            if (sync || hole.remainingTicks == ShenronPhase3HazardRules.BLACK_HOLE_QUIET_TICKS)
                syncBlackHoleVisual(level, hole, rate);
        }
        if (list.isEmpty()) BLACK_HOLES.remove(boss);
    }

    private static boolean canCapture(ShenronBossEntity boss, Entity entity) {
        if (entity instanceof LivingEntity living) return isValidTarget(boss, living);
        if (!entity.isAlive() || entity == boss || boss.isAlliedTo(entity) || entity.isAlliedTo(boss)
                || !AltarEncounter.affects(boss, entity)) return false;
        Entity owner = entity instanceof Projectile projectile ? projectile.getOwner() : null;
        return owner == null || owner != boss && !boss.isAlliedTo(owner) && !owner.isAlliedTo(boss);
    }

    private static void explodeBlackHole(ServerLevel level, ShenronBossEntity boss,
                                         BlackHole hole) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.BLACK_HOLE, hole.center);
        // Account for actual HP/absorption loss exactly once, then apply the
        // authored 40% bonus for each distinct captured entity/object.
        float damage = safeFloat(ShenronPhase3HazardRules.explosionDamage(hole.damageDealt, hole.capturedEntities.size()));
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ModDamageTypes.BLACK_HOLE_BLAST);
        DamageSource source = new DamageSource(type, boss, boss, hole.center);
        sendBlackHoleVisual(level, hole, BlackHoleVisualPacket.DETONATED);
        level.playSound(null, hole.center.x, hole.center.y, hole.center.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.8F, 0.42F);
        double radius = ShenronPhase3HazardRules.BLACK_HOLE_BLAST_RADIUS;
        AABB area = new AABB(hole.center, hole.center).inflate(radius);
        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class, area, entity -> isValidTarget(boss, entity))) {
            if (!canCast(boss) || boss.getCombatPhase() != hole.phase) return;
            if (victim.position().distanceToSqr(hole.center) > radius * radius) continue;
            ShenronCombatDamage.applyExactComponent(victim, source, damage);
        }
    }

    private static void syncBlackHoleVisual(ServerLevel level, BlackHole hole, double rate) {
        hole.visualRate = rate;
        sendBlackHoleVisual(level, hole, hole.remainingTicks);
    }

    private static void sendBlackHoleVisual(ServerLevel level, BlackHole hole, int remaining) {
        var packet = new BlackHoleVisualPacket(
                level.dimension().location(), hole.visualId, hole.center, remaining, (float) hole.visualRate);
        if (remaining == BlackHoleVisualPacket.CANCELLED) {
            // Also clear clients that moved out of the hazard's update radius.
            PacketDistributor.sendToPlayersInDimension(level, packet);
        } else {
            PacketDistributor.sendToPlayersNear(level, null, hole.center.x, hole.center.y, hole.center.z,
                    BlackHoleVisualPacket.VIEW_RADIUS, packet);
        }
    }

    private static void tickVoidOrbs(ServerLevel level, ShenronBossEntity boss) {
        List<VoidOrb> orbs = VOID_ORBS.get(boss);
        if (orbs == null) return;
        for (VoidOrb orb : List.copyOf(orbs)) {
            if (VOID_ORBS.get(boss) != orbs || !canCast(boss)) return;
            if (!orb.clock.advance(boss, orb.position)) {
                if (level.getGameTime() % VoidOrbPacket.IDLE_SYNC == 0)
                    syncVoidOrb(level, boss, orb, VoidOrbPacket.Stage.FLIGHT, orb.position);
                continue;
            }
            orb.age++;
            Vec3 from = orb.position;
            double step = orb.muzzleBlocked ? 0 : Math.min(VOID_ORB_SPEED, VOID_ORB_RANGE - orb.travelled);
            Vec3 next = from.add(orb.direction.scale(step));
            if (!voidOrbChunksLoaded(level, from, next)) {
                orbs.remove(orb);
                cancelVoidOrb(level, boss, orb.cast, from);
                continue;
            }
            boolean collided = orb.muzzleBlocked;
            if (!collided) {
                var wall = voidOrbWall(level, boss, from, next);
                collided = wall.getType() == HitResult.Type.BLOCK;
                orb.position = collided ? wall.getLocation() : next;
                orb.travelled += collided ? from.distanceTo(orb.position) : step;
            }
            double radius = voidOrbRadius(orb.travelled);
            AABB influence = new AABB(orb.position, orb.position).inflate(radius);
            for (LivingEntity victim : level.getEntitiesOfClass(
                    LivingEntity.class, influence, entity -> isValidTarget(boss, entity))) {
                if (VOID_ORBS.get(boss) != orbs || !canCast(boss)) return;
                Vec3 direction = orb.position.subtract(victim.position());
                double distance = direction.length();
                if (distance > radius || distance < 0.001D) continue;
                Vec3 pull = direction.scale(0.13D / distance);
                victim.setDeltaMovement(victim.getDeltaMovement().scale(0.80D).add(pull));
                victim.hurtMarked = true;
                if (orb.age % 10 == 0) {
                    double missingHp = Math.max(0.0D,
                            victim.getMaxHealth() - victim.getHealth());
                    victim.invulnerableTime = 0;
                    victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                            safeFloat((10.0D + missingHp * 0.02D) * damageScale(boss)));
                }
            }
            if (VOID_ORBS.get(boss) != orbs || !canCast(boss)) return;
            if (collided || orb.travelled >= VOID_ORB_RANGE - 0.0001D) {
                orbs.remove(orb);
                syncVoidOrb(level, boss, orb, VoidOrbPacket.Stage.IMPACT, from);
                explodeVoidOrb(level, boss, orb.position);
            } else syncVoidOrb(level, boss, orb, VoidOrbPacket.Stage.FLIGHT, from);
        }
        if (orbs.isEmpty()) VOID_ORBS.remove(boss, orbs);
    }

    private static void explodeVoidOrb(ServerLevel level, ShenronBossEntity boss,
                                       Vec3 position) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.VOID_ORB, position);
        AABB area = new AABB(position, position).inflate(VOID_ORB_BLAST);
        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class, area, entity -> isValidTarget(boss, entity))) {
                if (!canCast(boss)) return;
            double dx = Math.abs(victim.getX() - position.x);
            double dy = Math.abs(victim.getY() + victim.getBbHeight() * 0.5D - position.y);
            double dz = Math.abs(victim.getZ() - position.z);
            double extent = Math.max(dx, Math.max(dy, dz));
            if (extent > VOID_ORB_BLAST) continue;
            double multiplier = extent <= VOID_ORB_INNER ? 4.0D : extent <= VOID_ORB_MIDDLE ? 2.0D : 1.0D;
            double raw = (50.0D + Math.max(0.0F, victim.getHealth()) * 0.10D)
                    * multiplier * damageScale(boss);
            victim.invulnerableTime = 0;
            victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                    safeFloat(raw));
        }
    }

    private static void tickProjectiles(ServerLevel level, ShenronBossEntity boss) {
        List<VirtualProjectile> list = PROJECTILES.get(boss);
        if (list == null) return;
        List<AirSlashBarragePacket.Blade> frame = new ArrayList<>();
        Map<RadialCast, List<RadialSlashPacket.Ray>> nova = null;
        int sampledRelease = -1;
        long sampledCast = Long.MIN_VALUE;
        Vec3 sampledPalm = null;
        // Damage callbacks may cancel the phase and clear this collection.
        for (VirtualProjectile projectile : List.copyOf(list)) {
            if (!canCast(boss) || PROJECTILES.get(boss) != list) return;
            if (!list.contains(projectile)) continue;
            if (!projectile.castOwned && boss.tickCount < projectile.startTick) continue;
            if (projectile.kind == ProjectileKind.AIR_SLASH) {
                if (!projectile.launched) {
                    int age = com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.activeCastAge(boss, "AIR_SLASH_BARRAGE");
                    int scheduled = CastingSockets.barrageRelease(projectile.barrageSlot);
                    if (projectile.castOwned && (age < 0 || projectile.socketCastId != boss.socketCastId())) {
                        list.remove(projectile);
                        continue;
                    }
                    if (projectile.castOwned && age <= scheduled) continue;
                    if (scheduled != sampledRelease || projectile.socketCastId != sampledCast) {
                        sampledRelease = scheduled;
                        sampledCast = projectile.socketCastId;
                        var hand = CastingSockets.barrageHand(projectile.barrageSlot);
                        Vec3 palm = CastingSockets.shenron(boss, "air_slash_barrage", scheduled, hand).point();
                        Vec3 chest = CastingSockets.shenron(boss, "air_slash_barrage", scheduled, CastingSockets.Socket.CHEST).point();
                        sampledPalm = voidOrbChunksLoaded(level, chest, palm)
                                && voidOrbWall(level, boss, chest, palm).getType() == HitResult.Type.MISS ? palm : null;
                    }
                    Vec3 start = sampledPalm;
                    if (start == null) {
                        list.remove(projectile);
                        continue;
                    }
                    Vec3 aim = projectile.barrageAim.subtract(start).normalize();
                    if (aim.lengthSqr() > .001) {
                        projectile.direction = barrageDirection(aim, projectile.barrageSlot);
                        projectile.barrageLanes = AirSlashBarrageProfile.lanes(projectile.direction, projectile.barrageSlot);
                    }
                    projectile.barrageAim = null;
                    CastingDebug.trace(boss, start, start.add(projectile.direction), 0);
                    projectile.position = start;
                    projectile.launched = true;
                }
                advanceBarrageBlade(level, boss, list, projectile, frame);
                continue;
            }
            if (projectile.kind == ProjectileKind.GIANT_ARROW) {
                advanceGiantArrow(level, boss, list, projectile);
                continue;
            }
            var ray = advanceRadialSlash(level, boss, list, projectile);
            if (ray != null) {
                if (nova == null) nova = new LinkedHashMap<>();
                nova.computeIfAbsent(projectile.radial.cast(), ignored -> new ArrayList<>(RadialSlashPacket.COUNT)).add(ray);
            }
        }
        if (PROJECTILES.get(boss) != list || !canCast(boss)) return;
        if (!frame.isEmpty()) AirSlashBarragePacket.send(level, boss, frame);
        if (nova != null) for (var entry : nova.entrySet()) {
            var cast = entry.getKey();
            RadialSlashPacket.send(level, boss, cast.id(), cast.origin(), cast.offset(), entry.getValue());
        }
        if (list.isEmpty()) PROJECTILES.remove(boss);
    }

    private static RadialSlashPacket.Ray advanceRadialSlash(ServerLevel level, ShenronBossEntity boss,
                                                  List<VirtualProjectile> list, VirtualProjectile blade) {
        RadialRay ray = blade.radial;
        double fromDistance = RadialSlashPacket.RANGE - blade.remainingDistance;
        long now = level.getGameTime();
        if (!blade.clock.advance(boss, blade.position)) {
            if (fromDistance <= 0 || now - blade.visualUpdate < 5) return null;
            blade.visualUpdate = now;
            return new RadialSlashPacket.Ray(ray.slot(), (float) fromDistance,
                    (float) fromDistance, false, List.of());
        }

        Vec3 from = blade.position;
        double movement = Math.min(blade.speed(), blade.remainingDistance);
        double radius = .7;
        var candidates = level.getEntitiesOfClass(LivingEntity.class,
                segmentBox(from, from.add(blade.direction.scale(movement)), radius),
                target -> isValidTarget(boss, target) && !blade.hitEntities.contains(target.getId()));
        List<RadialSlashPacket.Contact> contacts = null;
        boolean finished = false;
        for (double moved = 0; moved < movement; moved += .5) {
            double step = Math.min(.5, movement - moved);
            Vec3 next = from.add(blade.direction.scale(step));
            if (!ChunkAvailability.hasChunk(level, BlockPos.containing(next))) {
                finished = true;
                break;
            }
            BlockHitResult wall = level.clip(new ClipContext(from, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            if (wall.getType() == HitResult.Type.BLOCK) {
                blade.remainingDistance -= Math.min(step, from.distanceTo(wall.getLocation()));
                from = wall.getLocation();
                if (contacts == null) contacts = new ArrayList<>(RadialSlashPacket.CONTACT_LIMIT);
                contacts.add(new RadialSlashPacket.Contact((float) (RadialSlashPacket.RANGE - blade.remainingDistance),
                        wall.getDirection()));
                finished = true;
                break;
            }
            for (LivingEntity victim : candidates) {
                if (!canCast(boss) || PROJECTILES.get(boss) != list) return null;
                if (blade.hitEntities.contains(victim.getId()) || !isValidTarget(boss, victim)) continue;
                AABB bounds = victim.getBoundingBox().inflate(radius);
                Vec3 at = bounds.contains(from) ? from : bounds.clip(from, next).orElse(null);
                if (at == null || level.clip(new ClipContext(at, victim.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.BLOCK) continue;
                blade.hitEntities.add(victim.getId());
                ArenaResonance.impact(boss, ArenaResonanceProfile.RADIAL_SLASH, at);
                hitRadialSlash(boss, victim);
                if (contacts == null) contacts = new ArrayList<>(RadialSlashPacket.CONTACT_LIMIT);
                if (contacts.size() < RadialSlashPacket.CONTACT_LIMIT - 1)
                    contacts.add(new RadialSlashPacket.Contact((float) (fromDistance + moved + from.distanceTo(at)), null));
            }
            from = next;
            blade.remainingDistance -= step;
        }
        if (!canCast(boss) || PROJECTILES.get(boss) != list) return null;
        blade.position = from;
        blade.visualUpdate = now;
        finished |= blade.remainingDistance <= .001;
        if (finished) list.remove(blade);
        return new RadialSlashPacket.Ray(ray.slot(), (float) fromDistance,
                (float) (RadialSlashPacket.RANGE - blade.remainingDistance), finished,
                contacts == null ? List.of() : List.copyOf(contacts));
    }

    private static void advanceBarrageBlade(ServerLevel level, ShenronBossEntity boss,
                                           List<VirtualProjectile> list, VirtualProjectile blade,
                                           List<AirSlashBarragePacket.Blade> output) {
        Vec3 from = blade.position;
        float travel = (float) (AirSlashBarrageProfile.RANGE - blade.remainingDistance);
        long now = level.getGameTime();
        if (!blade.clock.advance(boss, from)) {
            // A temporally frozen blade holds its last authoritative endpoint.
            if (travel > 0 && now - blade.visualUpdate >= 4) {
                output.add(barrageFrame(blade, from, from, travel, false, List.of()));
                blade.visualUpdate = now;
            }
            return;
        }

        double movement = Math.min(blade.speed(), blade.remainingDistance);
        Vec3 end = from.add(blade.direction.scale(movement));
        if (!barrageChunksLoaded(level, from, end)) {
            output.add(barrageFrame(blade, from, from, travel, true, List.of()));
            list.remove(blade);
            return;
        }
        if (travel == 0) level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.HOSTILE, .66F, 1.03F + (blade.barrageSlot % 5) * .09F);

        BlockHitResult wall = null;
        double stop = movement;
        // The same five lanes sweep for terrain and entities, including the arc's shoulders.
        for (Vec3 lane : blade.barrageLanes) {
            Vec3 start = from.add(lane);
            BlockHitResult hit = level.clip(new ClipContext(start, start.add(blade.direction.scale(stop)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            if (hit.getType() == HitResult.Type.BLOCK) {
                stop = Math.clamp(hit.getLocation().subtract(start).dot(blade.direction), 0, stop);
                wall = hit;
            }
        }
        Vec3 to = from.add(blade.direction.scale(stop));
        var contacts = new ArrayList<AirSlashBarragePacket.Contact>();
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                segmentBox(from, to, AirSlashBarrageProfile.BROAD_RADIUS), target -> isValidTarget(boss, target))) {
            if (!canCast(boss) || PROJECTILES.get(boss) != list) return;
            if (blade.hitEntities.contains(victim.getId())) continue;
            Vec3 contact = barrageContact(level, boss, blade, from, to, victim, stop, wall != null);
            if (contact == null || !isValidTarget(boss, victim)) continue;
            blade.hitEntities.add(victim.getId());
            ArenaResonance.impact(boss, ArenaResonanceProfile.AIR_SLASH_BARRAGE, contact);
            float before = victim.getHealth() + victim.getAbsorptionAmount();
            hitMagic(boss, victim, AIR_SLASH_MAGIC_DAMAGE);
            if (boss.usesPhase5Tactics() && victim.getHealth() + victim.getAbsorptionAmount() < before)
                com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss, "AIR_SLASH_BARRAGE", victim);
            if (contacts.size() < AirSlashBarragePacket.CONTACT_LIMIT - 1)
                contacts.add(new AirSlashBarragePacket.Contact(contact, null));
        }
        if (PROJECTILES.get(boss) != list || !canCast(boss)) return;
        if (wall != null) contacts.add(new AirSlashBarragePacket.Contact(wall.getLocation(), wall.getDirection()));
        if (!contacts.isEmpty()) {
            Vec3 at = contacts.getLast().at();
            level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, .48F, 1.18F);
        }
        blade.position = to;
        blade.remainingDistance -= stop;
        blade.visualUpdate = now;
        boolean done = wall != null || blade.remainingDistance <= .001;
        output.add(barrageFrame(blade, from, to, travel, done, contacts));
        if (done) list.remove(blade);
    }

    private static AirSlashBarragePacket.Blade barrageFrame(VirtualProjectile blade, Vec3 from, Vec3 to,
            float travel, boolean terminal, List<AirSlashBarragePacket.Contact> contacts) {
        return new AirSlashBarragePacket.Blade(blade.visualId, blade.barrageSlot, from, to,
                blade.direction, travel, terminal, contacts);
    }

    private static Vec3 barrageContact(ServerLevel level, ShenronBossEntity boss, VirtualProjectile blade,
                                       Vec3 from, Vec3 to, LivingEntity victim, double stop, boolean wall) {
        AABB bounds = victim.getBoundingBox().inflate(AirSlashBarrageProfile.BODY_RADIUS);
        Vec3 center = victim.getBoundingBox().getCenter(), nearest = null;
        double best = stop + (wall ? -1.0e-6 : 1.0e-6);
        for (Vec3 lane : blade.barrageLanes) {
            Vec3 start = from.add(lane);
            Vec3 at = bounds.contains(start) ? start : bounds.clip(start, to.add(lane)).orElse(null);
            if (at == null) continue;
            double distance = start.distanceTo(at);
            if (distance < best && level.clip(new ClipContext(at, center, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.MISS) {
                nearest = at;
                best = distance;
            }
        }
        return nearest;
    }

    private static boolean barrageChunksLoaded(ServerLevel level, Vec3 from, Vec3 to) {
        double r = AirSlashBarrageProfile.BROAD_RADIUS;
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            double px = x == 0 ? Math.min(from.x, to.x) - r : Math.max(from.x, to.x) + r;
            double pz = z == 0 ? Math.min(from.z, to.z) - r : Math.max(from.z, to.z) + r;
            if (!ChunkAvailability.hasChunk(level, BlockPos.containing(px, from.y, pz))) return false;
        }
        return true;
    }

    private static void advanceGiantArrow(ServerLevel level, ShenronBossEntity boss,
                                          List<VirtualProjectile> list, VirtualProjectile arrow) {
        Vec3 origin = arrow.position;
        float travel = (float) (GIANT_ARROW_RANGE - arrow.remainingDistance);
        long now = level.getGameTime();
        if (!arrow.clock.advance(boss, origin)) {
            if (travel > 0 && now - arrow.visualUpdate >= 5) {
                GiantArrowPacket.send(level, boss, arrow.visualId, GiantArrowPacket.Cue.FLIGHT, origin, origin,
                        arrow.direction, travel, null);
                arrow.visualUpdate = now;
            }
            return;
        }
        double movement = Math.min(arrow.speed(), arrow.remainingDistance);
        Vec3 end = origin.add(arrow.direction.scale(movement));
        var candidates = level.getEntitiesOfClass(LivingEntity.class, segmentBox(origin, end, 1.2D),
                target -> isValidTarget(boss, target));
        GiantArrowPacket.Cue cue = GiantArrowPacket.Cue.FLIGHT;
        Direction face = null;
        Vec3 tip = origin;
        for (double moved = 0; moved < movement; moved += .5) {
            double distance = Math.min(.5, movement - moved);
            Vec3 next = tip.add(arrow.direction.scale(distance));
            if (!ChunkAvailability.hasChunk(level, BlockPos.containing(next))) {
                cue = GiantArrowPacket.Cue.END;
                break;
            }
            BlockHitResult wall = level.clip(new ClipContext(tip, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            boolean blocked = wall.getType() == HitResult.Type.BLOCK;
            Vec3 contact = giantArrowContact(level, boss, candidates, tip, blocked ? wall.getLocation() : next);
            if (contact != null && (!blocked || tip.distanceToSqr(contact) < tip.distanceToSqr(wall.getLocation()))) {
                tip = contact;
                cue = GiantArrowPacket.Cue.IMPACT;
                break;
            }
            if (blocked) {
                tip = wall.getLocation();
                face = wall.getDirection();
                cue = GiantArrowPacket.Cue.IMPACT;
                break;
            }
            tip = next;
            arrow.remainingDistance -= distance;
        }
        arrow.position = tip;
        arrow.visualUpdate = now;
        if (cue == GiantArrowPacket.Cue.FLIGHT && arrow.remainingDistance <= .001D)
            cue = GiantArrowPacket.Cue.END;
        if (cue != GiantArrowPacket.Cue.FLIGHT) list.remove(arrow);
        GiantArrowPacket.send(level, boss, arrow.visualId, cue, origin, tip, arrow.direction, travel, face);
        if (travel == 0) level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.TRIDENT_THROW, SoundSource.HOSTILE, 1.65F, .56F);
        if (cue == GiantArrowPacket.Cue.IMPACT) explodeGiantArrow(level, boss, tip);
    }

    private static Vec3 giantArrowContact(ServerLevel level, ShenronBossEntity boss,
                                          List<LivingEntity> targets, Vec3 from, Vec3 to) {
        Vec3 nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (LivingEntity victim : targets) {
            if (!isValidTarget(boss, victim)) continue;
            AABB bounds = victim.getBoundingBox().inflate(1.2D);
            Vec3 contact = bounds.contains(from) ? from : bounds.clip(from, to).orElse(null);
            if (contact == null) continue;
            double candidate = from.distanceToSqr(contact);
            if (candidate < distance && level.clip(new ClipContext(contact, victim.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.MISS) {
                distance = candidate;
                nearest = contact;
            }
        }
        return nearest;
    }

    private static void explodeGiantArrow(ServerLevel level, ShenronBossEntity boss,
                                          Vec3 center) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.GIANT_ARROW, center);
        AABB area = new AABB(center.x - 3.5D, center.y - 3.5D, center.z - 3.5D,
                center.x + 3.5D, center.y + 3.5D, center.z + 3.5D);
        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class, area, entity -> isValidTarget(boss, entity))) {
                if (!canCast(boss)) return;
            if (victim.position().distanceToSqr(center) > 12.25D) continue;
            float healthBefore=victim.getHealth()+victim.getAbsorptionAmount();
            double scale = damageScale(boss);
            double maximumHealth = Math.max(0.0D, victim.getMaxHealth());
            victim.invulnerableTime = 0;
            victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                    safeFloat((100.0D + maximumHealth * 0.02D) * scale));
            if (victim.isAlive()) {
                victim.invulnerableTime = 0;
                victim.hurt(boss.damageSources().source(DamageTypes.EXPLOSION, boss),
                        safeFloat((60.0D + maximumHealth * 0.03D) * scale));
            }
            if(boss.usesPhase5Tactics()&&victim.getHealth()+victim.getAbsorptionAmount()<healthBefore)
                com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss,"GIANT_ARROW",victim);
        }
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.8F, 0.72F);
    }

    private static void hitRadialSlash(ShenronBossEntity boss, LivingEntity victim) {
        double currentHealth = Math.max(0.0D, victim.getHealth());
        double scale = damageScale(boss);
        victim.invulnerableTime = 0;
        victim.hurt(boss.damageSources().mobAttack(boss),
                safeFloat((10.0D + currentHealth * 0.02D) * scale));
        if (victim.isAlive()) {
            victim.invulnerableTime = 0;
            victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                    safeFloat(currentHealth * 0.02D * scale));
        }
    }

    private static void hitMagic(ShenronBossEntity boss, LivingEntity victim,
                                 double baseDamage) {
        // Each projectile has its own hit set and bypasses the preceding
        // slash's vanilla hurt timer when it reaches the victim.
        victim.invulnerableTime = 0;
        victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                safeFloat(baseDamage * damageScale(boss)));
    }

    private static AABB segmentBox(Vec3 from, Vec3 to, double inflation) {
        return new AABB(Math.min(from.x, to.x), Math.min(from.y, to.y),
                Math.min(from.z, to.z), Math.max(from.x, to.x),
                Math.max(from.y, to.y), Math.max(from.z, to.z)).inflate(inflation);
    }

    private static double damageScale(ShenronBossEntity boss) {
        return boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
    }

    private static float safeFloat(double value) {
        if (!Double.isFinite(value) || value <= 0.0D) return 0.0F;
        return (float) Math.min(value, Float.MAX_VALUE);
    }

    private static boolean canCast(ShenronBossEntity boss) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return boss != null && boss.isAlive() && boss.hasAdvancedCombatSkills()
                && !boss.isCombatSuppressed() && boss.level() instanceof ServerLevel;
    }

    private static boolean isValidTarget(ShenronBossEntity boss, LivingEntity target) {
        return target != null && target.isAlive() && target != boss
                && AltarEncounter.affects(boss, target)
                && !boss.isAlliedTo(target) && !target.isAlliedTo(boss)
                && !(target instanceof Player player
                && (player.isCreative() || player.isSpectator()));
    }

    private static void clearBoss(ShenronBossEntity boss) {
        ESCAPES.remove(boss);
        List<Tornado> oldTornadoes = TORNADOES.remove(boss);
        if (oldTornadoes != null) {
            for (Tornado tornado : oldTornadoes) {
                discardVisual(boss, tornado);
            }
        }
        List<BlackHole> oldHoles = BLACK_HOLES.remove(boss);
        if (oldHoles != null && boss.level() instanceof ServerLevel level) {
            for (BlackHole hole : oldHoles) sendBlackHoleVisual(level, hole, BlackHoleVisualPacket.CANCELLED);
        }
        List<VirtualProjectile> oldProjectiles = PROJECTILES.remove(boss);
        if (oldProjectiles != null && boss.level() instanceof ServerLevel level
                && oldProjectiles.stream().anyMatch(projectile -> projectile.kind == ProjectileKind.AIR_SLASH))
            AirSlashBarragePacket.clear(level, boss);
        if (oldProjectiles != null && boss.level() instanceof ServerLevel level
                && oldProjectiles.stream().anyMatch(projectile -> projectile.kind == ProjectileKind.GIANT_ARROW))
            GiantArrowPacket.send(level, boss, 0, GiantArrowPacket.Cue.CLEAR,
                    Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0, null);
        if (oldProjectiles != null && boss.level() instanceof ServerLevel level
                && oldProjectiles.stream().anyMatch(projectile -> projectile.kind == ProjectileKind.RADIAL_SLASH))
            RadialSlashPacket.clear(level, boss);
        cancelVoidOrbCharge(boss);
        List<VoidOrb> oldOrbs = VOID_ORBS.remove(boss);
        if (oldOrbs != null && boss.level() instanceof ServerLevel level)
            for (var orb : oldOrbs) cancelVoidOrb(level, boss, orb.cast, orb.position);
        if (REFLECTIONS.remove(boss) != null && boss.level() instanceof ServerLevel level)
            ReflectShieldPacket.send(level, boss, ReflectShieldPacket.Cue.CLEAR, 0, 0, null);
    }

    public static void clearForBoss(ShenronBossEntity boss) {
        if (boss != null) clearBoss(boss);
    }

    /** Runtime hazards cannot survive chunk unload, so cancel them explicitly. */
    @SubscribeEvent
    public static void onBossLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss
                && !event.getLevel().isClientSide) clearBoss(boss);
    }
}
