package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalEntityTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Native accents for existing client-side combat receipts. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CombatBursts {
    public enum Cue {
        BLACK_HOLE, METEOR, SHENRON_BEAM, LINDVER_BEAM, AURA, SHENRON_SLASH, LINDVER_SLASH, EXPLOSION, CINEMATIC,
        PORTAL_MIST, SCULK_MIST, EMBER_SMOKE, END_MIST, GROUND_DUST, DEATH_ASH,
        DOMAIN_SOUL, DOMAIN_ASH, DOMAIN_VOID,
        VOID_INTAKE, VOID_WAKE, VOID_CRYSTAL, VOID_BREAK, VOID_DUST,
        DEATH_PALL, DEATH_SOUL, DEATH_COAL, DEATH_FALLOUT, DEATH_RUPTURE,
        SCULK_FOG, SCULK_SOUL, SCULK_BLOOM, SCULK_RESONANCE, SCULK_ECHO,
        STORM_SPRAY, TEPHRA, SOUL_WAKE, VEIL, RIFT_LEAK, CINDER,
        BOLT_SPARKS, ELECTRIC_ARC, GROUND_DISCHARGE, STORM_FLASH, IMPACT_DUST, ROCK_FRAGMENT, SCORCH_SMOKE, WATER_SPLASH,
        STEAM_BURST, RIFT_SHARDS, REALITY_DUST, VOID_STREAM, SOLAR_PLASMA, CORONA_WISP, ACCRETION_DUST, GRAVITY_STREAM,
        GAZE_CHARGE, GAZE_IMPACT, SPECTRAL_TRAIL, REALITY_FRAGMENT, COLLAPSE_WAVE, HOT_SAND, EMBER, ICE_SHARD,
        TERRAIN_DUST, FRACTURE_DUST, ROCK_CHIPS, WIND_DEBRIS, SAND_CLOUD, ASH_FALL, GROUND_FOG,
        FOG_TENDRIL, SHADOW_MIST, SHADOW_DISSOLVE, BLACK_DROPLET, RAIN_SPLASH, CORROSIVE_STEAM, SURFACE_RIPPLE,
        RELIC_ORBIT, ENERGY_ABSORB, RESONANCE_BURST, LAVA_SPLASH, MOLTEN_DROP, MAGMA_FRAGMENT, HEAT_SMOKE,
        FIRE_TORNADO, FLAME_TRAIL, EMBER_BURST, SOUL_TRAIL, SOUL_FLAME, SOUL_DISSOLVE, CEILING_DUST,
        RELIC_FORMATION, RELIC_CLAIM, RELIC_ABYSS_MIST, RELIC_RUIN_EMBERS, RELIC_ETERNITY_SPLINTERS,
        RELIC_SEALING, RELIC_CONVERGENCE, RELIC_CANCEL,
        GATEWAY_SOUL, GATEWAY_CINDER, GATEWAY_CRYSTAL, GATEWAY_MIST, GATEWAY_SPARK, GATEWAY_DEBRIS;

        boolean relic() { return name().startsWith("RELIC_"); }

        boolean environmental() {
            if (relic() || name().startsWith("GATEWAY_")) return true;
            return switch (this) {
                case STORM_SPRAY, TEPHRA, SOUL_WAKE, VEIL, RIFT_LEAK, CINDER,
                        BOLT_SPARKS, ELECTRIC_ARC, GROUND_DISCHARGE, STORM_FLASH, IMPACT_DUST, ROCK_FRAGMENT, SCORCH_SMOKE, WATER_SPLASH,
                        STEAM_BURST, RIFT_SHARDS, REALITY_DUST, VOID_STREAM, SOLAR_PLASMA, CORONA_WISP, ACCRETION_DUST, GRAVITY_STREAM,
                        GAZE_CHARGE, GAZE_IMPACT, SPECTRAL_TRAIL, REALITY_FRAGMENT, COLLAPSE_WAVE, HOT_SAND, EMBER, ICE_SHARD,
                        TERRAIN_DUST, FRACTURE_DUST, ROCK_CHIPS, WIND_DEBRIS, SAND_CLOUD, ASH_FALL, GROUND_FOG,
                        FOG_TENDRIL, SHADOW_MIST, SHADOW_DISSOLVE, BLACK_DROPLET, RAIN_SPLASH, CORROSIVE_STEAM, SURFACE_RIPPLE,
                        RELIC_ORBIT, ENERGY_ABSORB, RESONANCE_BURST, LAVA_SPLASH, MOLTEN_DROP, MAGMA_FRAGMENT, HEAT_SMOKE,
                        FIRE_TORNADO, FLAME_TRAIL, EMBER_BURST, SOUL_TRAIL, SOUL_FLAME, SOUL_DISSOLVE, CEILING_DUST -> true;
                default -> false;
            };
        }
    }

    record Owner(int id, long started, boolean awakening) {
        boolean expired(ClientLevel level, long now) {
            return !(level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity boss)
                    || !boss.isAlive() || boss.isInvisible()
                    || com.bich.shenron.world.fracture.GuardianAppearance.started(boss) != started
                    || awakening && now >= com.bich.shenron.world.fracture.GuardianAppearance.awakeningEnd(boss);
        }
    }

    private CombatBursts() {}

    public static boolean play(Cue cue, Object source, long beat, Vec3 position, Vec3 direction) {
        if (!CinematicRenderPipeline.mainView() || !Double.isFinite(position.lengthSqr())) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || !mc.gameRenderer.getMainCamera().isInitialized()) return false;
        int particles = mc.options.particles().get().getId();
        if (particles >= 2) return false;
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        double distance = camera.distanceToSqr(position);
        int range = source instanceof Owner ? 79 : 56;
        if (!Double.isFinite(distance) || distance > range * range) return false;
        return VfxDirector.burst(mc.level, cue, source, beat, position, direction,
                CinematicMaterials.reduced() || particles != 0 || distance > 25 * 25);
    }

    public static void stop(Cue cue, Object source) {
        if (CinematicRenderPipeline.mainView()) VfxDirector.stopBurst(cue, source);
    }

    @SubscribeEvent
    public static void entityTick(EntityTickEvent.Post event) {
        var actor = event.getEntity();
        if (actor.level() != Minecraft.getInstance().level || !actor.isAlive() || actor.isInvisible()) return;
        if (actor instanceof LindverEntity lindver && !LindverRenderer.shenronEncounter(lindver)) {
            long tick = TemporalEntityTime.time(lindver);
            LindverUltimateLaserRenderer.tickBurst(lindver, tick);
            if (tick % 14 == 0 && lindver.isSummoning())
                play(Cue.AURA, lindver.getUUID(), tick, lindver.position().add(0, .45, 0), null);
        } else if (actor instanceof ShenronBossEntity boss && ShenronFinalRageAuraRenderer.active(boss)) {
            long tick = TemporalEntityTime.time(boss);
            if (tick % 14 == 0) play(Cue.AURA, boss.getUUID(), tick, boss.position().add(0, .3, 0), null);
        }
    }

    @EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
    public static final class Reload {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resources -> {
                SkillMomentRenderer.clearParticles();
                com.bich.shenron.client.particle.ShenronThroatGrabParticle.clearHolds();
                BurstEmitter.reload(resources);
                PhotonSkillVfx.reload();
                VfxRegistry.reload(resources);
                VfxRenderBackend.release();
            });
        }
    }
}
