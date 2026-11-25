package com.bich.shenron.combat;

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
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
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

/**
 * Server-authoritative Phase 3 hazards and virtual projectiles.
 * Long-lived effects keep ticking independently from the combat Goal, so a
 * tornado or black hole does not disappear when Shenron starts another skill.
 */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronPhase3SkillSystem {
    private static final int AIR_SLASH_COUNT = 18;
    private static final double AIR_SLASH_MAGIC_DAMAGE = 36.0D;
    private static final DustParticleOptions RAINBOW_DUST =
            new DustParticleOptions(new Vector3f(0.78F, 0.88F, 1.0F), 1.65F);
    private static final DustParticleOptions ORB_DUST =
            new DustParticleOptions(new Vector3f(0.43F, 0.16F, 0.86F), 1.8F);
    private static final Map<ShenronBossEntity, List<Tornado>> TORNADOES =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, List<BlackHole>> BLACK_HOLES =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, List<VirtualProjectile>> PROJECTILES =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, List<VoidOrb>> VOID_ORBS =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, Integer> REFLECTION_END_TICK =
            new WeakHashMap<>();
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
            case "AIR_SLASH_BARRAGE" -> projectiles+AIR_SLASH_COUNT<=ShenronTacticalRules.Phase3.MAX_PROJECTILES;
            case "RADIAL_SLASH" -> projectiles+64<=ShenronTacticalRules.Phase3.MAX_PROJECTILES;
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
            if(!level.hasChunkAt(block)||!level.getWorldBorder().isWithinBounds(body)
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
                double delay=Math.max(0,projectile.startTick-entry.getKey().tickCount);
                if(arrival+1.5<delay)continue;
                double speed=projectileSpeed(projectile.kind),flight=Math.max(0,arrival-delay);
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
        case AIR_SLASH -> 3.2D;case RADIAL_SLASH -> 2.5D;case GIANT_ARROW -> 6D;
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
        private final Vec3 center;
        private final AABB area;
        private final int phase;
        private int remainingTicks = ShenronSilverTornadoEntity.DURATION_TICKS;
        // Store the visual's UUID, not the Entity: otherwise a weak owner map
        // can keep an entire ServerLevel strongly reachable through this value.
        private final UUID visualId;

        private Tornado(Vec3 center, ShenronBossEntity owner, ShenronSilverTornadoEntity visual) {
            this.center = center;
            this.area = new AABB(center.x - TORNADO_HALF_WIDTH, center.y - TORNADO_BELOW_BASE,
                    center.z - TORNADO_HALF_WIDTH, center.x + TORNADO_HALF_WIDTH,
                    center.y + TORNADO_ABOVE_BASE, center.z + TORNADO_HALF_WIDTH);
            this.phase = owner.getCombatPhase();
            this.visualId = visual.getUUID();
        }
    }

    private static final class BlackHole {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private final UUID visualId = UUID.randomUUID();
        private final Vec3 center;
        private int remainingTicks;
        private double visualRate;
        private final Set<UUID> capturedEntities = new HashSet<>();
        private double damageDealt;

        private BlackHole(Vec3 center, double rate) {
            this.center = center;
            this.remainingTicks = ShenronPhase3HazardRules.BLACK_HOLE_TICKS;
            this.visualRate = rate;
        }
    }

    private static final class VirtualProjectile {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private Vec3 position;
        private final Vec3 direction;
        private final int startTick;
        private final ProjectileKind kind;
        private final Set<Integer> hitEntities = new HashSet<>();
        private double remainingDistance;

        private VirtualProjectile(Vec3 position, Vec3 direction, int startTick,
                                  ProjectileKind kind, double remainingDistance) {
            this.position = position;
            this.direction = direction.normalize();
            this.startTick = startTick;
            this.kind = kind;
            this.remainingDistance = remainingDistance;
        }
    }

    private static final class VoidOrb {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private Vec3 position;
        private final Vec3 direction;
        private double travelled;
        private int age;

        private VoidOrb(Vec3 position, Vec3 direction) {
            this.position = position;
            this.direction = direction.normalize();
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
                && ShenronHazardCapacity.available(existing == null ? 0 : existing.size(),
                        ShenronHazardCapacity.TORNADOES) > 0;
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
        if(boss.usesBattlefieldTactics()){
            spawnTacticalTornadoes(boss);return;
        }
        ServerLevel level = (ServerLevel) boss.level();
        List<Tornado> list = TORNADOES.computeIfAbsent(boss, ignored -> new ArrayList<>());
        int available = ShenronHazardCapacity.available(list.size(), ShenronHazardCapacity.TORNADOES);
        for (int i = 0; i < Math.min(ShenronHazardCapacity.TORNADOES, available); i++) {
            double x = boss.getX() + (boss.getRandom().nextDouble() - 0.5D) * 36.0D;
            double z = boss.getZ() + (boss.getRandom().nextDouble() - 0.5D) * 36.0D;
            BlockPos column = BlockPos.containing(x, boss.getY(), z);
            if (!level.hasChunkAt(column)) continue;
            double groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    (int) Math.floor(x), (int) Math.floor(z));
            Vec3 center = new Vec3(x, groundY, z);
            if (!level.hasChunkAt(BlockPos.containing(center))
                    || !level.getWorldBorder().isWithinBounds(BlockPos.containing(center))) continue;
            ShenronSilverTornadoEntity visual = ShenronSilverTornadoEntity.create(
                    level, boss, center.x, center.y, center.z);
            if (visual == null || !level.addFreshEntity(AltarEncounter.inherit(boss, visual))) continue;
            ArenaResonance.clusterImpact(boss, ArenaResonanceProfile.TORNADO_FIELD, center);
            list.add(new Tornado(center, boss, visual));
        }
    }
    private static void spawnTacticalTornadoes(ShenronBossEntity boss){
        LivingEntity target=boss.getTarget();
        if(!tacticalCapacity(boss,"TORNADO_FIELD"))return;
        Vec3 escape=prepareEscape(boss,target,true);if(escape==null)return;
        ServerLevel level=(ServerLevel)boss.level();
        Vec3 side=new Vec3(-escape.z,0,escape.x);
        for(int i=0;i<ShenronTacticalRules.Phase3.MAX_TORNADOES;i++){
            double offset=(i%2==0?1:-1)*(1+i/2)*ShenronTacticalRules.Phase3.TORNADO_LANE_OFFSET;
            Vec3 point=target.position().add(side.scale(offset)).add(escape);
            // Keep all four authored columns inside the boss-centred 36x36 field.
            point=new Vec3(Math.max(boss.getX()-17,Math.min(boss.getX()+17,point.x)),point.y,
                    Math.max(boss.getZ()-17,Math.min(boss.getZ()+17,point.z)));
            BlockPos column=BlockPos.containing(point);if(!level.hasChunkAt(column))continue;
            double floor=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            Vec3 center=new Vec3(point.x,floor,point.z);
            AABB volume=new AABB(center,center).inflate(1,2,1).move(0,2,0);
            if(Math.abs(floor-target.getY())>3||!level.getWorldBorder().isWithinBounds(volume)
                    ||!level.noCollision(volume)||level.containsAnyLiquid(volume))continue;
            ShenronSilverTornadoEntity visual=ShenronSilverTornadoEntity.create(level,boss,center.x,center.y,center.z);
            if(visual!=null&&level.addFreshEntity(AltarEncounter.inherit(boss, visual))) {
                ArenaResonance.clusterImpact(boss, ArenaResonanceProfile.TORNADO_FIELD, center);
                TORNADOES.computeIfAbsent(boss,ignored->new ArrayList<>())
                        .add(new Tornado(center, boss, visual));
            }
        }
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

    public static void spawnBlackHole(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !canSpawnCloneBlackHole(boss)
                || !isValidTarget(boss, target)) return;
        Vec3 center = target.position().add(0.0D,
                target.getBbHeight() * 0.45D, 0.0D);
        if(boss.usesBattlefieldTactics()){
            if(!tacticalCapacity(boss,"BLACK_HOLE")||prepareEscape(boss,target,true)==null||boss.getPhase3AimPoint()==null)return;
            center=boss.getPhase3AimPoint();
            // Spawn outside the current capture radius; moving into the warned zone remains punishable.
            if(target.position().distanceToSqr(center)<20.25)return;
        }
        ServerLevel level = (ServerLevel) boss.level();
        BlackHole hole = new BlackHole(center, TemporalDominion.rateAt(level, center.x, center.y, center.z));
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
        Vec3 origin = boss.getEyePosition().add(0.0D, -0.2D, 0.0D);
        if(boss.usesBattlefieldTactics()&&!tacticalCapacity(boss,"AIR_SLASH_BARRAGE"))return;
        Vec3 baseDirection = tacticalAim(boss,target).subtract(origin);
        if (baseDirection.lengthSqr() < 0.001D) baseDirection = boss.getLookAngle();
        baseDirection = baseDirection.normalize();
        for (int i = 0; i < AIR_SLASH_COUNT; i++) {
            double spread = (i - 8.5D) * 0.0075D;
            double cos = Math.cos(spread);
            double sin = Math.sin(spread);
            Vec3 direction = new Vec3(
                    baseDirection.x * cos - baseDirection.z * sin,
                    baseDirection.y,
                    baseDirection.x * sin + baseDirection.z * cos);
            list.add(new VirtualProjectile(origin, direction, boss.tickCount + i * 2,
                    ProjectileKind.AIR_SLASH, 42.0D));
        }
        ArenaResonance.impact(boss, ArenaResonanceProfile.AIR_SLASH_BARRAGE, origin.add(baseDirection.scale(2)));
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"AIR_SLASH_BARRAGE");
    }

    public static void launchRadialSlashes(ShenronBossEntity boss) {
        if (!canCast(boss)) return;
        if(boss.usesBattlefieldTactics()&&!tacticalCapacity(boss,"RADIAL_SLASH"))return;
        List<VirtualProjectile> list =
                PROJECTILES.computeIfAbsent(boss, ignored -> new ArrayList<>());
        Vec3 origin = boss.position().add(0.0D, boss.getBbHeight() * 0.55D, 0.0D);
        int count = 60 + boss.getRandom().nextInt(5);
        double offset = boss.getRandom().nextDouble() * Math.PI * 2.0D;
        for (int i = 0; i < count; i++) {
            double angle = offset + Math.PI * 2.0D * i / count;
            Vec3 direction = new Vec3(Math.cos(angle),
                    (boss.getRandom().nextDouble() - 0.5D) * 0.16D, Math.sin(angle));
            list.add(new VirtualProjectile(origin, direction, boss.tickCount + i / 4,
                    ProjectileKind.RADIAL_SLASH, 18.0D));
        }
        ArenaResonance.impact(boss, ArenaResonanceProfile.RADIAL_SLASH, origin);
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"RADIAL_SLASH");
    }

    public static void launchGiantArrow(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !isValidTarget(boss, target)) return;
        Vec3 origin = boss.getEyePosition();
        Vec3 predicted = target.getEyePosition().add(target.getDeltaMovement().scale(3.0D));
        if(boss.usesBattlefieldTactics()){
            if(!boss.hasLineOfSight(target)||!tacticalCapacity(boss,"GIANT_ARROW"))return;
            predicted=tacticalAim(boss,target);
        }
        Vec3 direction = predicted.subtract(origin);
        if (direction.lengthSqr() < 0.001D) direction = boss.getLookAngle();
        PROJECTILES.computeIfAbsent(boss, ignored -> new ArrayList<>())
                .add(new VirtualProjectile(origin, direction, boss.tickCount,
                        ProjectileKind.GIANT_ARROW, 72.0D));
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"GIANT_ARROW");
    }

    /** Skill 17: an expanding sphere with a fixed launch heading. */
    public static void launchVoidOrb(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !isValidTarget(boss, target)) return;
        if(boss.usesBattlefieldTactics()&&(!tacticalCapacity(boss,"VOID_ORB")||prepareEscape(boss,target,true)==null))return;
        Vec3 direction = tacticalAim(boss,target).subtract(boss.getEyePosition());
        if (direction.lengthSqr() < 0.0001D) direction = boss.getLookAngle();
        direction = direction.normalize();
        if(boss.usesBattlefieldTactics()){
            Vec3 escape=prepareEscape(boss,target,true),origin=boss.getEyePosition(),segment=direction.scale(24);
            if(escape==null||boss.getPhase3AimPoint()==null)return;
            for(double d=0;d<=ShenronTacticalRules.Phase3.ESCAPE_DISTANCE;d+=ShenronTacticalRules.Phase3.ROUTE_STEP){
                Vec3 point=target.position().add(escape.scale(d));
                double t=net.minecraft.util.Mth.clamp(point.subtract(origin).dot(segment)/segment.lengthSqr(),0,1);
                if(point.distanceToSqr(origin.add(segment.scale(t)))<ShenronTacticalRules.Phase3.ORB_ESCAPE_MARGIN
                        *ShenronTacticalRules.Phase3.ORB_ESCAPE_MARGIN)return;
            }
        }
        Vec3 start = boss.getEyePosition().add(direction.scale(1.6D));
        VOID_ORBS.computeIfAbsent(boss, ignored -> new ArrayList<>())
                .add(new VoidOrb(start, direction));
    }

    public static void startReflection(ShenronBossEntity boss, int ticks) {
        if (canCast(boss) && ticks > 0) {
            REFLECTION_END_TICK.put(boss, boss.tickCount + ticks);
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"REFLECT_SHIELD");
        }
    }

    /**
     * Returns true when the incoming hit must be canceled. Reflection protects
     * Shenron even when the source has no living owner.
     */
    public static boolean tryReflectDamage(ShenronBossEntity boss,
                                           DamageSource source, float incomingDamage) {
        Integer endTick = REFLECTION_END_TICK.get(boss);
        if (endTick == null || boss.tickCount >= endTick || reflectingDamage
                || !Float.isFinite(incomingDamage) || incomingDamage <= 0.0F) {
            return false;
        }

        LivingEntity attacker = null;
        if (source.getEntity() instanceof LivingEntity livingOwner) {
            attacker = livingOwner;
        } else if (source.getDirectEntity() instanceof LivingEntity livingDirect) {
            attacker = livingDirect;
        }
        if (attacker != null && attacker.isAlive() && attacker != boss
                && !boss.isAlliedTo(attacker)) {
            double reflected = incomingDamage * 3.0D;
            reflectingDamage = true;
            try {
                attacker.invulnerableTime = 0;
                LivingEntity recipient=attacker;
                DamageSource reflectionSource=boss.damageSources().source(DamageTypes.MAGIC,boss);
                ShenronCombatDamage.exactBudget(reflectionSource,()->recipient.hurt(reflectionSource,
                        safeFloat(reflected)));
            } finally {
                reflectingDamage = false;
            }
        }
        return true;
    }

    private static final double BEAM_RANGE = 36.0D;

    public static void chargeBeam(ShenronBossEntity boss, LivingEntity target, int cast, int remaining) {
        if (!canCast(boss) || !isValidTarget(boss, target)
                || !(boss.level() instanceof ServerLevel level)) return;
        Vec3 start = boss.getEyePosition();
        Vec3 aim = tacticalAim(boss, target).subtract(start);
        if (aim.lengthSqr() < 0.001D) aim = boss.getLookAngle();
        BlockHitResult warning = traceBeam(level, boss, start, aim.normalize(), Math.min(aim.length(), BEAM_RANGE));
        sendBeam(level, boss, cast, remaining, start, warning.getLocation(), null, null);
        if (remaining == Phase3BeamPacket.DURATION) {
            level.playSound(null, start.x, start.y, start.z,
                    SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.1F, 0.66F);
        }
    }

    public static void cancelBeam(ShenronBossEntity boss, int cast) {
        if (boss.level() instanceof ServerLevel level) {
            Vec3 eye = boss.getEyePosition();
            sendBeam(level, boss, cast, Phase3BeamPacket.CANCELLED, eye, eye, null, null);
        }
    }

    public static void fireBeam(ShenronBossEntity boss, LivingEntity target) {
        fireBeam(boss, target, boss.tickCount, Phase3BeamPacket.FIRE_TICKS);
    }

    public static void fireBeam(ShenronBossEntity boss, LivingEntity target, int cast, int remaining) {
        if (!canCast(boss) || !isValidTarget(boss, target)
                || !(boss.level() instanceof ServerLevel level)) return;
        Vec3 start = boss.getEyePosition();
        Vec3 direction = tacticalAim(boss, target).subtract(start);
        if (direction.lengthSqr() < 0.001D) direction = boss.getLookAngle();
        BlockHitResult wall = traceBeam(level, boss, start, direction.normalize(), BEAM_RANGE);
        Vec3 end = wall.getLocation();
        Direction face = wall.getType() == HitResult.Type.BLOCK ? wall.getDirection() : null;

        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"PHASE3_BEAM");
        Vec3 firstTarget = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                segmentBox(start, end, Phase3BeamPacket.RADIUS), entity -> isValidTarget(boss, entity))) {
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
        sendBeam(level, boss, cast, remaining, start, end, face, firstTarget);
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

    private static BlockHitResult traceBeam(ServerLevel level, ShenronBossEntity boss, Vec3 start,
                                            Vec3 direction, double range) {
        double loadedRange = 0;
        for (double distance = 0; distance <= range; distance += 0.5D) {
            if (!level.hasChunkAt(BlockPos.containing(start.add(direction.scale(distance))))) break;
            loadedRange = distance;
        }
        return level.clip(new ClipContext(start, start.add(direction.scale(loadedRange)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
    }

    private static void sendBeam(ServerLevel level, ShenronBossEntity boss, int cast, int remaining,
                                 Vec3 start, Vec3 end, Direction wall, Vec3 firstTarget) {
        Vec3 midpoint = start.lerp(end, 0.5);
        double view = Phase3BeamPacket.VIEW_RADIUS + (remaining == Phase3BeamPacket.CANCELLED ? BEAM_RANGE : 0);
        PacketDistributor.sendToPlayersNear(level, null, midpoint.x, midpoint.y, midpoint.z, view,
                new Phase3BeamPacket(level.dimension().location(), boss.getId(), cast, remaining,
                        start, end, wall, firstTarget));
    }

    public static void punishAbsorption(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss) || !isValidTarget(boss, target)) return;
        float absorption = target.getAbsorptionAmount();
        if (!Float.isFinite(absorption) || absorption <= 0.0F) return;
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"ABSORPTION_PUNISH");
        target.invulnerableTime = 0;
        target.hurt(boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss),
                safeFloat(absorption * damageScale(boss)));
    }

    @SubscribeEvent
    public static void afterBossTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ShenronBossEntity boss)
                || !(boss.level() instanceof ServerLevel level)) return;
        if (!boss.isAlive() || !boss.hasAdvancedCombatSkills() || boss.isCombatSuppressed()) {
            clearBoss(boss);
            return;
        }
        Integer reflectionEnd = REFLECTION_END_TICK.get(boss);
        if (reflectionEnd != null) {
            if (boss.tickCount >= reflectionEnd) {
                REFLECTION_END_TICK.remove(boss);
            } else if (boss.tickCount % 2 == 0) {
                double radius = 2.15D;
                for (int i = 0; i < 14; i++) {
                    double angle = Math.PI * 2.0D * i / 14.0D + boss.tickCount * 0.18D;
                    level.sendParticles(RAINBOW_DUST,
                            boss.getX() + Math.cos(angle) * radius,
                            boss.getY() + 1.2D + Math.sin(angle * 2.0D) * 0.45D,
                            boss.getZ() + Math.sin(angle) * radius,
                            1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
            }
        }
    }

    @SubscribeEvent
    public static void worldTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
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
            if (boss.getCombatPhase() != tornado.phase || !level.hasChunkAt(BlockPos.containing(tornado.center))) {
                discardVisual(boss, tornado);
                iterator.remove();
                continue;
            }
            if (!(level.getEntity(tornado.visualId) instanceof ShenronSilverTornadoEntity visual) || visual.isRemoved()) {
                iterator.remove();
                continue;
            }
            Vec3 center = tornado.center;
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
                            net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 200, 0));
                    ShenronAbyssVortex.applyVortex(level, victim, boss);
                }
                if (pulse) {
                    victim.invulnerableTime = 0;
                    victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                            safeFloat(6.0D * damageScale(boss)));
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
            if (!level.hasChunkAt(BlockPos.containing(hole.center))) {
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
            if (--hole.remainingTicks < 0) {
                explodeBlackHole(level, boss, hole);
                iterator.remove();
                continue;
            }
            AABB area = new AABB(hole.center, hole.center).inflate(ShenronPhase3HazardRules.BLACK_HOLE_PULL_RADIUS);
            for (Entity entity : level.getEntities(boss, area,
                    other -> other.isAlive() && other != boss && !boss.isAlliedTo(other) && !other.isAlliedTo(boss)
                            && AltarEncounter.affects(boss, other)
                            && !(other instanceof Player player
                            && (player.isCreative() || player.isSpectator())))) {
                if (!canCast(boss)) return;
                Vec3 delta = hole.center.subtract(entity.position());
                double distance = Math.max(0.35D, delta.length());
                Vec3 pull = delta.scale(Math.min(0.42D, 0.15D + 0.55D / distance) / distance);
                entity.setDeltaMovement(entity.getDeltaMovement().scale(0.62D).add(pull));
                hole.capturedEntities.add(entity.getUUID());
                if (entity instanceof LivingEntity victim && isValidTarget(boss, victim)) {
                    float beforeHealth = victim.getHealth();
                    float beforeAbsorption = victim.getAbsorptionAmount();
                    victim.invulnerableTime = 0;
                    victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                            safeFloat(ShenronPhase3HazardRules.BLACK_HOLE_MAGIC_PER_TICK * damageScale(boss)));
                    if (victim.isAlive() && canCast(boss)) {
                        victim.invulnerableTime = 0;
                        victim.hurt(boss.damageSources().source(
                                ModDamageTypes.SHENRON_VOID, boss),
                                safeFloat(ShenronPhase3HazardRules.BLACK_HOLE_VOID_PER_TICK * damageScale(boss)));
                    }
                    // Count damage that actually landed on HP or absorption.
                    hole.damageDealt += Math.max(0.0F, beforeHealth - victim.getHealth())
                            + Math.max(0.0F,
                            beforeAbsorption - victim.getAbsorptionAmount());
                    victim.hurtMarked = true;
                }
            }
            if (BLACK_HOLES.get(boss) != list) return; // Damage callbacks can clear the owner.
            if (hole.remainingTicks == 0) {
                explodeBlackHole(level, boss, hole);
                iterator.remove();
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

    private static void explodeBlackHole(ServerLevel level, ShenronBossEntity boss,
                                         BlackHole hole) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.BLACK_HOLE, hole.center);
        // Account for actual HP/absorption loss exactly once, then apply the
        // authored 40% bonus for each distinct captured entity/object.
        double total = ShenronPhase3HazardRules.explosionDamage(
                damageScale(boss), hole.damageDealt, hole.capturedEntities.size());
        double radius = ShenronPhase3HazardRules.BLACK_HOLE_BLAST_RADIUS;
        AABB area = new AABB(hole.center, hole.center).inflate(radius);
        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class, area, entity -> isValidTarget(boss, entity))) {
                if (!canCast(boss)) return;
            if (victim.position().distanceToSqr(hole.center) > radius * radius) continue;
            // Both independently attributed components receive the full authored budget.
            float component = safeFloat(total);
            victim.invulnerableTime = 0;
            victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss), component);
            if (victim.isAlive()) {
                victim.invulnerableTime = 0;
                victim.hurt(boss.damageSources().source(DamageTypes.EXPLOSION, boss), component);
            }
        }
        sendBlackHoleVisual(level, hole, BlackHoleVisualPacket.DETONATED);
        level.playSound(null, hole.center.x, hole.center.y, hole.center.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.8F, 0.42F);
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
        Iterator<VoidOrb> iterator = orbs.iterator();
        while (iterator.hasNext()) {
            VoidOrb orb = iterator.next();
            if (!orb.clock.advance(boss, orb.position)) continue;
            orb.age++;
            double remaining = 24.0D - orb.travelled;
            double step = Math.min(0.45D, remaining);
            Vec3 next = orb.position.add(orb.direction.scale(step));
            BlockPos nextBlock = BlockPos.containing(next);
            if (!level.hasChunkAt(nextBlock)) {
                iterator.remove();
                continue;
            }
            boolean collided = !level.getBlockState(nextBlock)
                    .getCollisionShape(level, nextBlock).isEmpty();
            if (!collided) {
                orb.position = next;
                orb.travelled += step;
            }
            double radius = 1.25D + 1.75D * Math.min(1.0D, orb.travelled / 24.0D);
            AABB influence = new AABB(orb.position, orb.position).inflate(radius);
            for (LivingEntity victim : level.getEntitiesOfClass(
                    LivingEntity.class, influence, entity -> isValidTarget(boss, entity))) {
                if (!canCast(boss)) return;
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
            level.sendParticles(ORB_DUST, orb.position.x, orb.position.y,
                    orb.position.z, 12, radius * 0.42D, radius * 0.42D,
                    radius * 0.42D, 0.008D);
            if (collided || orb.travelled >= 24.0D - 0.0001D) {
                explodeVoidOrb(level, boss, orb.position);
                iterator.remove();
            }
        }
        if (orbs.isEmpty()) VOID_ORBS.remove(boss);
    }

    private static void explodeVoidOrb(ServerLevel level, ShenronBossEntity boss,
                                       Vec3 position) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.VOID_ORB, position);
        AABB area = new AABB(position, position).inflate(6.0D);
        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class, area, entity -> isValidTarget(boss, entity))) {
                if (!canCast(boss)) return;
            double dx = Math.abs(victim.getX() - position.x);
            double dy = Math.abs(victim.getY() + victim.getBbHeight() * 0.5D - position.y);
            double dz = Math.abs(victim.getZ() - position.z);
            if (dx > 6.0D || dy > 6.0D || dz > 6.0D) continue;
            double multiplier = dx <= 1.5D && dy <= 1.5D && dz <= 1.5D ? 4.0D
                    : dx <= 3.0D && dy <= 3.0D && dz <= 3.0D ? 2.0D : 1.0D;
            double raw = (50.0D + Math.max(0.0F, victim.getHealth()) * 0.10D)
                    * multiplier * damageScale(boss);
            victim.invulnerableTime = 0;
            victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                    safeFloat(raw));
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                position.x, position.y, position.z, 2, 0.4D, 0.4D, 0.4D, 0.0D);
        level.sendParticles(ORB_DUST, position.x, position.y, position.z,
                100, 4.0D, 4.0D, 4.0D, 0.12D);
        level.playSound(null, position.x, position.y, position.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.8F, 0.55F);
    }

    private static void tickProjectiles(ServerLevel level, ShenronBossEntity boss) {
        List<VirtualProjectile> list = PROJECTILES.get(boss);
        if (list == null) return;
        // Damage callbacks may cancel the phase and clear this collection.
        for (VirtualProjectile projectile : List.copyOf(list)) {
            if (!canCast(boss) || PROJECTILES.get(boss) != list) return;
            if (!list.contains(projectile)) continue;
            if (boss.tickCount < projectile.startTick) continue;
            if (!projectile.clock.advance(boss, projectile.position)) continue;
            double speed = projectileSpeed(projectile.kind);
            boolean remove = false;
            double movement = Math.min(speed, projectile.remainingDistance);
            double radius = projectile.kind == ProjectileKind.GIANT_ARROW ? 1.2D : 0.7D;
            Vec3 travelEnd = projectile.position.add(projectile.direction.scale(movement));
            List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                    segmentBox(projectile.position, travelEnd, radius),
                    entity -> isValidTarget(boss, entity));
            for (double moved = 0.0D; moved < movement && !remove; moved += 0.5D) {
                double step = Math.min(0.5D, movement - moved);
                Vec3 next = projectile.position.add(projectile.direction.scale(step));
                BlockPos blockPos = BlockPos.containing(next);
                if (!level.hasChunkAt(blockPos)) {
                    remove = true;
                    break;
                }
                net.minecraft.world.phys.HitResult obstacle = level.clip(new net.minecraft.world.level.ClipContext(
                        projectile.position, next, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, boss));
                if (obstacle.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                    if (projectile.kind == ProjectileKind.GIANT_ARROW) {
                        explodeGiantArrow(level, boss, projectile.position);
                    }
                    remove = true;
                    break;
                }
                Vec3 from = projectile.position;
                List<LivingEntity> hits = new ArrayList<>();
                for (LivingEntity victim : candidates) {
                    if (!isValidTarget(boss, victim)) continue;
                    AABB bounds = victim.getBoundingBox().inflate(radius);
                    if (!bounds.contains(from) && bounds.clip(from, next).isEmpty()) continue;
                    Vec3 contact = bounds.contains(from) ? from : bounds.clip(from, next).orElse(next);
                    if (level.clip(new net.minecraft.world.level.ClipContext(contact,
                            victim.getBoundingBox().getCenter(), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, boss)).getType()
                            == net.minecraft.world.phys.HitResult.Type.BLOCK) continue;
                    hits.add(victim);
                }
                if (projectile.kind == ProjectileKind.GIANT_ARROW && !hits.isEmpty()) {
                    explodeGiantArrow(level, boss, next);
                    remove = true;
                } else {
                    for (LivingEntity victim : hits) {
                        if (!canCast(boss) || PROJECTILES.get(boss) != list) return;
                        if (!projectile.hitEntities.add(victim.getId())) continue;
                        ArenaResonance.impact(boss, projectile.kind == ProjectileKind.AIR_SLASH
                                ? ArenaResonanceProfile.AIR_SLASH_BARRAGE : ArenaResonanceProfile.RADIAL_SLASH, next);
                        if (projectile.kind == ProjectileKind.AIR_SLASH) {
                            float before=victim.getHealth()+victim.getAbsorptionAmount();
                            hitMagic(boss, victim, AIR_SLASH_MAGIC_DAMAGE);
                            if(boss.usesPhase5Tactics()&&victim.getHealth()+victim.getAbsorptionAmount()<before)
                                com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss,"AIR_SLASH_BARRAGE",victim);
                        } else {
                            hitRadialSlash(boss, victim);
                        }
                    }
                }
                projectile.position = next;
                projectile.remainingDistance -= step;
                level.sendParticles(projectile.kind == ProjectileKind.GIANT_ARROW
                                ? ParticleTypes.END_ROD : RAINBOW_DUST,
                        next.x, next.y, next.z,
                        projectile.kind == ProjectileKind.GIANT_ARROW ? 5 : 2,
                        0.12D, 0.12D, 0.12D, 0.0D);
            }
            if (!remove && projectile.remainingDistance <= 0.001D) {
                if (projectile.kind == ProjectileKind.GIANT_ARROW) {
                    explodeGiantArrow(level, boss, projectile.position);
                }
                remove = true;
            }
            if (remove) list.remove(projectile);
        }
        if (list.isEmpty()) PROJECTILES.remove(boss);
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
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                center.x, center.y, center.z, 3, 1.2D, 1.2D, 1.2D, 0.08D);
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
        PROJECTILES.remove(boss);
        VOID_ORBS.remove(boss);
        REFLECTION_END_TICK.remove(boss);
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
