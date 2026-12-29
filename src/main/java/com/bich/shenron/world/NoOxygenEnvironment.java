package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModDamageTypes;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class NoOxygenEnvironment {
    private static final String EXPOSURE_TICKS = "ShenronVoidNoOxygenTicks";
    private static final double CINEMATIC_RANGE = 96;

    private NoOxygenEnvironment() { }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var realm = server.getLevel(UnknownRealm.KEY);
        if (realm == null || realm.players().isEmpty() || !server.tickRateManager().runsNormally()) return;
        for (var player : server.getPlayerList().getPlayers()) {
            if (player.serverLevel() != realm || !syncStatus(player)) continue;
            var data = player.getPersistentData();
            int interval = NoOxygenConfig.INTERVAL_TICKS.get();
            int elapsed = Math.min(interval - 1, Math.max(0, data.getInt(EXPOSURE_TICKS))) + 1;
            if (elapsed < interval) {
                data.putInt(EXPOSURE_TICKS, elapsed);
                continue;
            }

            data.remove(EXPOSURE_TICKS);
            float damage = NoOxygenConfig.DAMAGE.get().floatValue();
            if (damage > 0 && !cinematicNearby(player)) {
                player.hurt(realm.damageSources().source(ModDamageTypes.NO_OXYGEN), damage);
            }
        }
    }

    private static boolean inRealm(ServerPlayer player) {
        return player.isAlive() && player.level().dimension().equals(UnknownRealm.KEY);
    }

    private static boolean eligibleMode(ServerPlayer player) {
        var mode = player.gameMode.getGameModeForPlayer();
        return mode == GameType.SURVIVAL || mode == GameType.ADVENTURE;
    }

    /** Starvation, potion healing and every other dimension still use the normal rules. */
    public static boolean blocksNaturalRegeneration(Player player) {
        return player instanceof ServerPlayer serverPlayer && inRealm(serverPlayer) && eligibleMode(serverPlayer)
                && NoOxygenConfig.DAMAGE.get() > 0;
    }

    private static boolean syncStatus(ServerPlayer player) {
        boolean exposed = inRealm(player);
        boolean active = exposed && eligibleMode(player);
        if (active) {
            if (!player.hasEffect(ModMobEffects.NO_OXYGEN)) {
                player.addEffect(new MobEffectInstance(ModMobEffects.NO_OXYGEN,
                        MobEffectInstance.INFINITE_DURATION, 0, false, false, true));
            }
        } else {
            if (player.hasEffect(ModMobEffects.NO_OXYGEN)) player.removeEffect(ModMobEffects.NO_OXYGEN);
            if (!exposed) player.getPersistentData().remove(EXPOSURE_TICKS);
        }
        return active;
    }

    private static boolean cinematicNearby(ServerPlayer player) {
        if (com.bich.shenron.world.altar.AltarCovenant.protects(player)) return true;
        var area = player.getBoundingBox().inflate(CINEMATIC_RANGE);
        return !player.serverLevel().getEntitiesOfClass(ShenronBossEntity.class, area,
                boss -> !boss.isShadowClone() && boss.distanceToSqr(player) <= CINEMATIC_RANGE * CINEMATIC_RANGE
                        && com.bich.shenron.world.altar.AltarEncounter.affects(boss, player)
                        && (boss.isAwakening() || boss.isPhaseFourSummoning() || boss.isDeathCharging()
                            || boss.isDeathLanding() || boss.isDeathCinematic())).isEmpty();
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncStatus(player);
    }

    @SubscribeEvent
    public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncStatus(player);
    }

    @SubscribeEvent
    public static void cloned(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            event.getOriginal().getPersistentData().remove(EXPOSURE_TICKS);
            event.getEntity().getPersistentData().remove(EXPOSURE_TICKS);
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncStatus(player);
    }
}
