package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModDamageTypes;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.util.SplittableRandom;
import java.util.function.Consumer;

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
    private static final String GROUNDED = "HeavenlyPunishmentImpactOwner";
    private static final String IMPACT_END = "HeavenlyPunishmentImpactEnd";
    private static final ThreadLocal<Entity> RETURNING = new ThreadLocal<>();
    public enum State { CHARGING, PUNISHMENT, FINISHED }
    static final class BeamDamage extends net.minecraft.world.damagesource.DamageSource {
        BeamDamage(net.minecraft.world.damagesource.DamageSource source, ShenronBossEntity boss) {
            super(source.typeHolder(),boss);
        }
    }
    public static int duration() { return CHARGE.get() + RAIN.get(); }
    public static State state(int tick) {
        if (tick < 0 || tick >= duration()) return State.FINISHED;
        return tick < CHARGE.get() ? State.CHARGING : State.PUNISHMENT;
    }
    public static void beams(ShenronBossEntity boss, int wave, Consumer<AABB> consumer) {
        beams(boss, wave, true, consumer);
    }

    private static void beams(ShenronBossEntity boss, int wave, boolean publishFloors, Consumer<AABB> consumer) {
        Vec3 center = boss.getRebirthAnchor();
        Level level = boss.level();
        int radius = RADIUS.get();
        var random = new SplittableRandom(boss.getUUID().getLeastSignificantBits() ^ (wave * 0x9E3779B97F4A7C15L));
        int count = Math.max(1,DENSITY.get() * Math.min(32, RAIN.get() - wave * 4) / 32);
        int[] floors;
        if (level.isClientSide) {
            var snapshot=boss.beamFloors();
            floors=snapshot.getIntArray("Floors");
            if (snapshot.getInt("Wave")!=wave || floors.length!=count) return;
        } else {
            floors=new int[count];
            java.util.Arrays.fill(floors,Integer.MIN_VALUE);
        }
        for (int index = 0; index < count; index++) {
            double across = index % 3 == 0 ? ((wave % 16 + random.nextDouble()) / 16) : random.nextDouble();
            double x = center.x + (2 * across - 1) * (radius - 2);
            double z = center.z + (2 * random.nextDouble() - 1) * (radius - 2);
            BlockPos column = BlockPos.containing(x,center.y,z);
            if (!level.isClientSide && level.hasChunkAt(column))
                floors[index]=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            if (floors[index]==Integer.MIN_VALUE) continue;
            double ground = floors[index];
            if (ground < center.y + 64) consumer.accept(new AABB(x-2,ground,z-2,x+2,center.y+64,z+2));
        }
        if (!level.isClientSide && publishFloors) boss.publishBeamFloors(wave,floors);
    }
    public static void tick(ServerLevel level, ShenronBossEntity boss, int tick) {
        Vec3 center = boss.getRebirthAnchor();
        int radius = RADIUS.get();
        AABB area = new AABB(center.x-radius,level.getMinBuildHeight(),center.z-radius,
                center.x+radius,level.getMaxBuildHeight(),center.z+radius);
        if (!boss.hasCombatCue("HEAVENLY_PUNISHMENT"))
            boss.beginCombatCue("HEAVENLY_PUNISHMENT", duration() - tick, center);
        int nextWaveTick = tick + 3 - CHARGE.get();
        if (nextWaveTick >= 0 && nextWaveTick < RAIN.get() && nextWaveTick % 4 == 0) {
            long strikeAt = level.getGameTime() + 3;
            int[] slot = {0};
            beams(boss, nextWaveTick / 4, false, beam -> SkyLaserPacket.send(level, boss.getId(),
                    strikeAt, slot[0]++, column(beam), strikeAt, (float) (beam.getXsize() * .5), SkyLaserPacket.Stage.WARNING));
        }
        if (state(tick) == State.CHARGING) {
            if (tick % 30 == 0) level.playSound(null,boss.blockPosition(),SoundEvents.BEACON_AMBIENT,
                    SoundSource.HOSTILE,1 + tick/(float)CHARGE.get(),.6F + tick/(float)CHARGE.get());
            for (var target : level.getEntitiesOfClass(LivingEntity.class, area,living -> valid(boss,living))) {
                target.getPersistentData().putUUID(CAPTOR,boss.getUUID());
                if (!target.hasEffect(ModMobEffects.HEAVENLY_PRESSURE) || tick % 10 == 0)
                    target.addEffect(new MobEffectInstance(ModMobEffects.HEAVENLY_PRESSURE,15,0,false,false,false));
            }
            return;
        }
        int rainTick = tick - CHARGE.get();
        if (rainTick == 0)
            boss.advanceCombatCue("HEAVENLY_PUNISHMENT", ShenronCombatCue.Stage.RELEASE, center);
        if (tick == duration() - 1)
            boss.advanceCombatCue("HEAVENLY_PUNISHMENT", ShenronCombatCue.Stage.AFTERMATH, center);
        if (rainTick == 0 || tick == duration()-1)
            level.playSound(null,boss.blockPosition(),ModSounds.SOVEREIGN_RELEASE.get(),SoundSource.HOSTILE,4, rainTick==0?1:.65F);
        if (rainTick % 4 != 0) return;
        var targets = level.getEntitiesOfClass(LivingEntity.class,area,living -> valid(boss,living));
        int[] visualSlot = {0};
        beams(boss,rainTick/4,beam -> {
            SkyLaserPacket.send(level, boss.getId(), level.getGameTime(), visualSlot[0]++,
                    column(beam), level.getGameTime(), (float) (beam.getXsize() * .5), SkyLaserPacket.Stage.IMPACT);
            if (level.random.nextInt(50)==0) level.playSound(null,beam.getCenter().x,beam.minY,beam.getCenter().z,
                    SoundEvents.LIGHTNING_BOLT_IMPACT,SoundSource.HOSTILE,2,.75F);
            for (var target : targets) {
                if (!target.isAlive() || !target.getBoundingBox().intersects(beam)) continue;
                float amount = (float)(BASE.get()+RATIO.get()*target.getMaxHealth());
                ShenronCombatDamage.applyExactComponent(target,new BeamDamage(boss.damageSources().mobAttack(boss),boss),amount);
                ShenronCombatDamage.applyExactComponent(target,new BeamDamage(boss.damageSources().magic(),boss),amount);
                ShenronCombatDamage.applyExactComponent(target,new BeamDamage(boss.damageSources().source(ModDamageTypes.SHENRON_VOID,boss),boss),amount);
                target.getPersistentData().putUUID(GROUNDED,boss.getUUID());
                target.getPersistentData().putLong(IMPACT_END,level.getGameTime()+20);
                target.addEffect(new MobEffectInstance(ModMobEffects.HEAVENLY_IMPACT,20,0,false,false,false));
            }
        });
    }
    private static SkyLaserPacket.Column column(AABB beam) {
        var at = beam.getCenter();
        return new SkyLaserPacket.Column(new Vec3(at.x, beam.maxY, at.z), new Vec3(at.x, beam.minY, at.z), true);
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
        var data = target.getPersistentData();
        if (data.hasUUID(GROUNDED)) {
            if (!(level.getEntity(data.getUUID(GROUNDED)) instanceof ShenronBossEntity owner)
                    || !owner.punishmentActive() || level.getGameTime()>=data.getLong(IMPACT_END)
                    || !target.hasEffect(ModMobEffects.HEAVENLY_IMPACT)) {
                target.removeEffect(ModMobEffects.HEAVENLY_IMPACT);
                data.remove(GROUNDED);
                data.remove(IMPACT_END);
            }
            else if (target instanceof ServerPlayer player) {
                if (player.isFallFlying()) player.stopFallFlying();
                if (player.getAbilities().flying) {
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
            }
        }
        var boss = captor(target);
        if (boss == null) return;
        Vec3 center = boss.getRebirthAnchor();
        if (Math.max(Math.abs(target.getX()-center.x),Math.abs(target.getZ()-center.z)) <= RADIUS.get()) return;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos spot : BlockPos.spiralAround(origin,5,net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.SOUTH)) {
            if (!level.hasChunkAt(spot)) continue;
            BlockPos floor = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,spot);
            Vec3 safe = Vec3.atBottomCenterOf(floor);
            AABB body = target.getBoundingBox().move(safe.subtract(target.position()));
            var support=level.getBlockState(floor.below());
            if (!level.getWorldBorder().isWithinBounds(floor) || !level.noCollision(target,body)
                    || level.containsAnyLiquid(body) || !support.isSolid()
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
