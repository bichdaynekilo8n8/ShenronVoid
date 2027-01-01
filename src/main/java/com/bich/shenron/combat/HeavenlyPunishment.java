package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModDamageTypes;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = "shenronvoid")
public final class HeavenlyPunishment {
    private static final ModConfigSpec.Builder CONFIG = new ModConfigSpec.Builder();
    public static final ModConfigSpec.IntValue CHARGE = CONFIG.defineInRange("chargeTicks",400,400,2400);
    public static final ModConfigSpec.IntValue RAIN = CONFIG.defineInRange("rainTicks",400,20,2400);
    public static final ModConfigSpec.IntValue RADIUS = CONFIG.defineInRange("radius",64,16,96);
    private static final ModConfigSpec.IntValue DENSITY = CONFIG.defineInRange("beamsPerWave",32,4,80);
    private static final ModConfigSpec.DoubleValue BASE = CONFIG.defineInRange("componentDamage",10D,0D,1000D);
    private static final ModConfigSpec.DoubleValue RATIO = CONFIG.defineInRange("componentMaxHealthRatio",.01D,0D,1D);
    public static final ModConfigSpec SPEC = CONFIG.build();
    private static final String CAPTOR = "HeavenlyPunishmentCaptor";
    private static final ThreadLocal<Entity> RETURNING = new ThreadLocal<>();
    public enum State { CHARGING, PUNISHMENT, FINISHED }
    static final class BeamDamage extends net.minecraft.world.damagesource.DamageSource {
        BeamDamage(net.minecraft.world.damagesource.DamageSource source, ShenronBossEntity boss) {
            super(source.typeHolder(),boss);
        }
    }
    public static int duration() { return CHARGE.get() + RAIN.get(); }

    public static int duration(ShenronBossEntity boss) {
        var cast = CASTS.get(boss);
        return cast == null ? duration() : cast.charge + cast.rain;
    }
    public static State state(int tick) {
        if (tick < 0 || tick >= duration()) return State.FINISHED;
        return tick < CHARGE.get() ? State.CHARGING : State.PUNISHMENT;
    }
    private static final Map<ShenronBossEntity, Cast> CASTS = new WeakHashMap<>();

    private static final class Cast {
        final long start;
        final int charge = CHARGE.get(), rain = RAIN.get(), radius = RADIUS.get(), density = DENSITY.get();
        final Vec3 center;
        final Map<Integer, PunishmentPacket.Wave> waves = new LinkedHashMap<>();

        Cast(ShenronBossEntity boss, long start) {
            this.start = start;
            this.center = boss.getRebirthAnchor();
        }

        AABB bounds(ServerLevel level) {
            return new AABB(center.x - radius, level.getMinBuildHeight(), center.z - radius,
                    center.x + radius, level.getMaxBuildHeight(), center.z + radius);
        }

        PunishmentPacket packet(ShenronBossEntity boss, boolean cancel, List<PunishmentPacket.Wave> waves) {
            return new PunishmentPacket(boss.level().dimension().location(), boss.getId(), start, center,
                    charge, rain, radius, cancel, waves);
        }
    }

    private static void broadcast(ServerLevel level, Cast cast, PunishmentPacket packet) {
        PacketDistributor.sendToPlayersNear(level, null, cast.center.x, cast.center.y, cast.center.z,
                220, packet);
    }

    public static void tick(ServerLevel level, ShenronBossEntity boss, int tick) {
        long now = level.getGameTime();
        long start = now - tick;
        Cast previous = CASTS.get(boss);
        boolean fresh = previous == null || previous.start != start;
        if (previous != null && fresh) {
            broadcast(level, previous, previous.packet(boss, true, List.of()));
            CASTS.remove(boss);
            if (tick == 0) DivineSuppression.release(boss);
        }
        Cast cast = CASTS.computeIfAbsent(boss, actor -> new Cast(actor, start));
        if (!boss.hasCombatCue("HEAVENLY_PUNISHMENT"))
            boss.beginCombatCue("HEAVENLY_PUNISHMENT", cast.charge + cast.rain - tick, cast.center);
        if (fresh) broadcast(level, cast, cast.packet(boss, false, List.of()));

        cast.waves.values().removeIf(wave -> now - wave.impact() >= PunishmentTimeline.TAIL);
        int rainTick = tick - cast.charge;
        int upcoming = rainTick + PunishmentTimeline.LEAD;
        if (upcoming >= 0 && upcoming < cast.rain && upcoming % 4 == 0) {
            var wave = plan(level, boss, cast, upcoming, now + PunishmentTimeline.LEAD);
            cast.waves.put(wave.id(), wave);
            var updates = tick % 40 == 0 ? List.copyOf(cast.waves.values()) : List.of(wave);
            broadcast(level, cast, cast.packet(boss, false, updates));
        } else if (tick % 40 == 0) {
            broadcast(level, cast, cast.packet(boss, false, List.copyOf(cast.waves.values())));
        }

        if (rainTick < 0) {
            for (var target : level.getEntitiesOfClass(LivingEntity.class, cast.bounds(level), living -> valid(boss, living))) {
                target.getPersistentData().putUUID(CAPTOR, boss.getUUID());
                if (!target.hasEffect(ModMobEffects.HEAVENLY_PRESSURE) || tick % 10 == 0)
                    target.addEffect(new MobEffectInstance(ModMobEffects.HEAVENLY_PRESSURE, 15, 0, false, false, false));
            }
            return;
        }
        if (rainTick == 0) {
            boss.advanceCombatCue("HEAVENLY_PUNISHMENT", ShenronCombatCue.Stage.RELEASE, cast.center);
            level.playSound(null, boss.blockPosition(), ModSounds.SOVEREIGN_RELEASE.get(), SoundSource.HOSTILE, 4, 1);
        }
        if (tick == cast.charge + cast.rain - 1)
            boss.advanceCombatCue("HEAVENLY_PUNISHMENT", ShenronCombatCue.Stage.AFTERMATH, cast.center);
        var wave = cast.waves.get(rainTick / 4);
        if (rainTick % 4 == 0 && wave != null && wave.impact() == now) strike(level, boss, cast, wave);
    }

    private static PunishmentPacket.Wave plan(ServerLevel level, ShenronBossEntity boss, Cast cast, int tick, long impact) {
        int id = tick / 4;
        var random = new SplittableRandom(boss.getUUID().getLeastSignificantBits() ^ cast.start ^ id * 0x9E3779B97F4A7C15L);
        var pattern = PunishmentTimeline.pattern(tick, cast.rain);
        int count = pattern == PunishmentTimeline.Pattern.VERDICT
                ? Math.max(1, (int)(cast.density * (.20 + .80 * (1 - PunishmentTimeline.fade(tick, cast.rain * .8, cast.rain)))))
                : cast.density;
        double extent = cast.radius - 2;
        double corridor = extent * .53 * Math.sin(id * .098);
        boolean pursues = pattern == PunishmentTimeline.Pattern.PURSUIT || pattern == PunishmentTimeline.Pattern.APOCALYPSE;
        var beams = new ArrayList<PunishmentPacket.Beam>(count);
        if (pursues) {
            var victims = level.getEntitiesOfClass(ServerPlayer.class, cast.bounds(level), player -> valid(boss, player));
            victims.sort(java.util.Comparator.comparingInt(Entity::getId));
            if (!victims.isEmpty()) for (int i = 0; i < Math.min(victims.size(), count / 3); i++) {
                var locked = victims.get((id + i) % victims.size()).position();
                addBeam(level, cast, beams, locked.x - cast.center.x, locked.z - cast.center.z, corridor, random);
            }
        }
        boolean sweep = pattern == PunishmentTimeline.Pattern.SWEEP
                || pattern == PunishmentTimeline.Pattern.APOCALYPSE && (id & 1) == 0;
        double sweepCenter = extent * Math.sin(id * .34);
        for (int attempt = 0; attempt < count * 5 && beams.size() < count; attempt++) {
            double x = random.nextDouble(-extent, extent), z = random.nextDouble(-extent, extent);
            if (sweep && attempt % 5 < 3) x = Math.clamp(sweepCenter + random.nextDouble(-18, 18), -extent, extent);
            addBeam(level, cast, beams, x, z, corridor, random);
        }
        return new PunishmentPacket.Wave(id, impact, List.copyOf(beams));
    }

    private static void addBeam(ServerLevel level, Cast cast, List<PunishmentPacket.Beam> beams,
                                double x, double z, double corridor, SplittableRandom random) {
        if (Math.abs(z - corridor) < 7 || Math.abs(x) > cast.radius - 2 || Math.abs(z) > cast.radius - 2) return;
        double worldX = cast.center.x + x, worldZ = cast.center.z + z;
        for (var beam : beams) {
            if (Math.abs(worldX - beam.foot().x) < 4.2 && Math.abs(worldZ - beam.foot().z) < 4.2) return;
        }
        int bx = net.minecraft.util.Mth.floor(worldX), bz = net.minecraft.util.Mth.floor(worldZ);
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        if (top <= level.getMinBuildHeight() || top >= cast.center.y + 64) return;
        var support = new BlockPos(bx, top - 1, bz);
        if (!level.getWorldBorder().isWithinBounds(support)) return;
        var shape = level.getBlockState(support).getCollisionShape(level, support);
        double floor = shape.isEmpty() ? top : support.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
        beams.add(new PunishmentPacket.Beam(new Vec3(worldX, floor, worldZ), random.nextLong()));
    }

    private static void strike(ServerLevel level, ShenronBossEntity boss, Cast cast, PunishmentPacket.Wave wave) {
        var hitboxes = new ArrayList<AABB>(wave.beams().size());
        for (var beam : wave.beams()) {
            var foot = BlockPos.containing(beam.foot());
            if (level.getChunkSource().getChunkNow(foot.getX() >> 4, foot.getZ() >> 4) != null)
                hitboxes.add(beam.bounds(cast.center));
        }
        if (hitboxes.isEmpty()) return;
        for (var target : level.getEntitiesOfClass(LivingEntity.class, cast.bounds(level), living -> valid(boss, living))) {
            if (hitboxes.stream().noneMatch(target.getBoundingBox()::intersects)) continue;
            float amount = (float)(BASE.get() + RATIO.get() * target.getMaxHealth());
            ShenronCombatDamage.applyExactComponent(target, new BeamDamage(boss.damageSources().mobAttack(boss), boss), amount);
            ShenronCombatDamage.applyExactComponent(target, new BeamDamage(boss.damageSources().magic(), boss), amount);
            ShenronCombatDamage.applyExactComponent(target, new BeamDamage(boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss), boss), amount);
            DivineSuppression.apply(boss, target);
        }
    }

    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ShenronBossEntity boss) || !(event.getEntity() instanceof ServerPlayer viewer)) return;
        var cast = CASTS.get(boss);
        if (cast != null && boss.punishmentActive())
            PacketDistributor.sendToPlayer(viewer, cast.packet(boss, false, List.copyOf(cast.waves.values())));
    }

    @SubscribeEvent public static void unload(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss && event.getLevel() instanceof ServerLevel level) {
            var cast = CASTS.remove(boss);
            if (cast != null) broadcast(level, cast, cast.packet(boss, true, List.of()));
        }
    }

    public static void finish(ShenronBossEntity boss) {
        CASTS.remove(boss);
        DivineSuppression.release(boss);
    }

    private static boolean valid(ShenronBossEntity boss, LivingEntity target) {
        return boss.isValidCombatTarget(target) || target instanceof ServerPlayer player && player.isCreative()
                && !player.isSpectator() && player.isAlive() && !boss.isAlliedTo(player)
                && com.bich.shenron.world.altar.AltarEncounter.affects(boss,player);
    }
    private static ShenronBossEntity captor(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.getPersistentData().hasUUID(CAPTOR)) return null;
        if (level.getEntity(entity.getPersistentData().getUUID(CAPTOR)) instanceof ShenronBossEntity boss
                && boss.punishmentActive() && state(boss.punishmentTick()) == State.CHARGING
                && entity.isAlive() && !entity.isSpectator()) return boss;
        entity.getPersistentData().remove(CAPTOR);
        if (entity instanceof LivingEntity target) target.removeEffect(ModMobEffects.HEAVENLY_PRESSURE);
        return null;
    }
    @SubscribeEvent
    public static void teleport(EntityTeleportEvent event) {
        if (RETURNING.get()!=event.getEntity() && locked(event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent
    public static void travel(EntityTravelToDimensionEvent event) {
        if (locked(event.getEntity())) event.setCanceled(true);
    }
    private static boolean locked(Entity entity) {
        if (captor(entity)!=null) return true;
        if (!(entity instanceof LivingEntity living) || !(entity.level() instanceof ServerLevel level)) return false;
        int radius=RADIUS.get();
        var area=new AABB(entity.getX()-radius,level.getMinBuildHeight(),entity.getZ()-radius,
                entity.getX()+radius,level.getMaxBuildHeight(),entity.getZ()+radius);
        for (var boss:level.getEntitiesOfClass(ShenronBossEntity.class,area,ShenronBossEntity::punishmentActive)) {
            Vec3 center=boss.getRebirthAnchor();
            if (state(boss.punishmentTick())==State.CHARGING && valid(boss,living)
                    && Math.max(Math.abs(center.x-entity.getX()),Math.abs(center.z-entity.getZ()))<=radius) {
                entity.getPersistentData().putUUID(CAPTOR,boss.getUUID());
                return true;
            }
        }
        return false;
    }
    @SubscribeEvent
    public static void enforce(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity target) || !(target.level() instanceof ServerLevel level)) return;
        if (target instanceof ShenronBossEntity caster && !caster.punishmentActive()) {
            var cancelled = CASTS.get(caster);
            if (cancelled != null && level.getGameTime() < cancelled.start + cancelled.charge + cancelled.rain - 1) {
                broadcast(level, cancelled, cancelled.packet(caster, true, List.of()));
                finish(caster);
            }
        }
        var boss = captor(target);
        if (boss == null) return;
        Vec3 center = boss.getRebirthAnchor();
        if (Math.max(Math.abs(target.getX()-center.x),Math.abs(target.getZ()-center.z)) <= RADIUS.get()) return;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos spot : BlockPos.spiralAround(origin,5,net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.SOUTH)) {
            if (!ChunkAvailability.hasChunk(level, spot)) continue;
            BlockPos floor = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,spot);
            Vec3 safe = Vec3.atBottomCenterOf(floor);
            AABB body = target.getBoundingBox().move(safe.subtract(target.position()));
            var support=level.getBlockState(floor.below());
            // Keep the existing terrain eligibility rule for safe return.
            @SuppressWarnings("deprecation")
            boolean solidSupport = support.isSolid();
            if (!level.getWorldBorder().isWithinBounds(floor) || !level.noCollision(target,body)
                    || level.containsAnyLiquid(body) || !solidSupport
                    || target.getType().isBlockDangerous(support) || target.getType().isBlockDangerous(level.getBlockState(floor))) continue;
            target.stopRiding();
            RETURNING.set(target);
            try {
                target.teleportTo(safe.x,safe.y,safe.z);
            } finally {
                RETURNING.remove();
            }
            target.setDeltaMovement(Vec3.ZERO);
            target.fallDistance=0;
            break;
        }
    }
}
