
package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.AltarSigilRenderer;
import com.bich.shenron.client.renderer.ShenronBossRenderer;
import com.bich.shenron.client.renderer.LindverRenderer;
import com.bich.shenron.client.renderer.LindverShadeRenderer;
import com.bich.shenron.client.renderer.LindverMagicSwordRenderer;
import com.bich.shenron.client.renderer.LindverFallingSwordRenderer;
import com.bich.shenron.client.renderer.LindverHomingOrbRenderer;
import com.bich.shenron.client.renderer.LindverEnderDragonShadowRenderer;
import com.bich.shenron.client.renderer.ShenronGiantSwordRenderer;
import com.bich.shenron.client.renderer.Sandstorm_Renderer;
import com.bich.shenron.client.renderer.WardenMinionRenderer;
import com.bich.shenron.client.particle.SandStormParticle;
import com.bich.shenron.client.particle.StormParticle;
import com.bich.shenron.client.particle.VoidSlashSwingParticle;
import com.bich.shenron.client.particle.AbyssSlashParticle;
import com.bich.shenron.client.particle.AbyssSilverAccentParticle;
import com.bich.shenron.client.particle.VoidPulseParticle;
import com.bich.shenron.client.particle.ShenronHealParticle;
import com.bich.shenron.client.particle.VoidTeleportParticle;
import com.bich.shenron.client.particle.SkyLaserParticle;
import com.bich.shenron.client.particle.ShenronShadowCloneParticle;
import com.bich.shenron.client.particle.ShenronPhase3CloneParticle;
import com.bich.shenron.client.particle.ShenronAreaCurseParticle;
import com.bich.shenron.client.particle.ShenronAbyssNovaParticle;
import com.bich.shenron.client.particle.ShenronVoidGraspParticle;
import com.bich.shenron.client.particle.ShenronThroatGrabParticle;
import com.bich.shenron.client.particle.ShenronDarkMeteorParticle;
import com.bich.shenron.client.particle.ShenronCounterBurstParticle;
import com.bich.shenron.client.particle.ShenronDeathWaveParticle;
import com.bich.shenron.client.particle.ShenronGiantSwordParticle;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModParticles;

import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

public class ModClientEvents {

    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event
    ) {
        event.registerEntityRenderer(ModEntities.RESTORATION_SWORD.get(),
                com.bich.shenron.client.renderer.ShenronRestorationSwordRenderer::new);
        event.registerEntityRenderer(
                ModEntities.SHENRON.get(),
                ShenronBossRenderer::new
        );
        event.registerEntityRenderer(ModEntities.LINDVER.get(), LindverRenderer::new);
        event.registerEntityRenderer(ModEntities.SHENRON_SUMMONING_CAGE.get(), AltarSigilRenderer::new);
        event.registerEntityRenderer(ModEntities.WARDEN_MINION.get(), WardenMinionRenderer::new);
        event.registerEntityRenderer(ModEntities.LINDVER_SHADE.get(), LindverShadeRenderer::new);
        event.registerEntityRenderer(ModEntities.LINDVER_MAGIC_SWORD.get(), LindverMagicSwordRenderer::new);
        event.registerEntityRenderer(ModEntities.LINDVER_FALLING_SWORD.get(), LindverFallingSwordRenderer::new);
        event.registerEntityRenderer(ModEntities.LINDVER_HOMING_ORB.get(), LindverHomingOrbRenderer::new);
        event.registerEntityRenderer(ModEntities.LINDVER_ENDER_DRAGON_SHADOW.get(),
                LindverEnderDragonShadowRenderer::new);
        event.registerEntityRenderer(ModEntities.SILVER_TORNADO.get(), Sandstorm_Renderer::new);
        event.registerEntityRenderer(ModEntities.ABYSS_VORTEX.get(),
                com.bich.shenron.client.renderer.AbyssVortexRenderer::new);
        event.registerEntityRenderer(ModEntities.GIANT_SWORD.get(), ShenronGiantSwordRenderer::new);
        event.registerEntityRenderer(ModEntities.GIANT_SHADOW.get(),
                com.bich.shenron.client.renderer.ShenronGiantShadowRenderer::new);
    }

    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.WITHER_SMOKE.get(), com.bich.shenron.client.particle.WitherParticle.Factory::new);
        event.registerSpriteSet(ModParticles.WITHER_ABSORB.get(), com.bich.shenron.client.particle.WitherParticle.Factory::new);
        event.registerSpriteSet(ModParticles.SOVEREIGN_SOUL.get(),
                com.bich.shenron.client.particle.SovereignSoulParticle.Factory::new);
        event.registerSpriteSet(ModParticles.STORM_TRAIL.get(), StormParticle.Factory::new);
        event.registerSpriteSet(ModParticles.SANDSTORM_MIST.get(), SandStormParticle.Factory::new);
        event.registerSpriteSet(ModParticles.VOID_SLASH_SWING.get(), VoidSlashSwingParticle.Factory::new);
        event.registerSpriteSet(ModParticles.ABYSS_SLASH.get(), AbyssSlashParticle.Factory::new);
        event.registerSpriteSet(ModParticles.ABYSS_SPARK.get(), AbyssSilverAccentParticle.SparkFactory::new);
        event.registerSpriteSet(ModParticles.ABYSS_MIST.get(), AbyssSilverAccentParticle.MistFactory::new);
        event.registerSpriteSet(ModParticles.ABYSS_SHARD.get(), AbyssSilverAccentParticle.ShardFactory::new);
        event.registerSpriteSet(ModParticles.VOID_PULSE.get(), VoidPulseParticle.Factory::new);
        event.registerSpriteSet(ModParticles.PHASE1_HEAL.get(), ShenronHealParticle.Factory::new);
        event.registerSpriteSet(ModParticles.VOID_TELEPORT.get(), VoidTeleportParticle.Factory::new);
        event.registerSpriteSet(ModParticles.SKY_LASER_BEAM.get(), SkyLaserParticle.BeamFactory::new);
        event.registerSpriteSet(ModParticles.SKY_LASER_SPARK.get(), SkyLaserParticle.SparkFactory::new);
        event.registerSpriteSet(ModParticles.SKY_LASER_IMPACT.get(), SkyLaserParticle.ImpactFactory::new);
        event.registerSpriteSet(ModParticles.AREA_CURSE.get(), ShenronAreaCurseParticle.Factory::new);
        event.registerSpriteSet(ModParticles.ABYSS_NOVA.get(), ShenronAbyssNovaParticle.Factory::new);
        event.registerSpriteSet(ModParticles.VOID_GRASP.get(), ShenronVoidGraspParticle.Factory::new);
        event.registerSpriteSet(ModParticles.THROAT_GRAB.get(), ShenronThroatGrabParticle.Factory::new);
        event.registerSpriteSet(ModParticles.DARK_METEOR.get(), ShenronDarkMeteorParticle.Factory::new);
        event.registerSpriteSet(ModParticles.COUNTER_BURST.get(), ShenronCounterBurstParticle.Factory::new);
        event.registerSpriteSet(ModParticles.SHENRON_DEATH_WAVE.get(), ShenronDeathWaveParticle.Factory::new);
        event.registerSpriteSet(ModParticles.SHADOW_CLONE_RING.get(), ShenronShadowCloneParticle.RingFactory::new);
        event.registerSpriteSet(ModParticles.SHADOW_CLONE_VEIL.get(), ShenronShadowCloneParticle.VeilFactory::new);
        event.registerSpriteSet(ModParticles.SHADOW_CLONE_SHARD.get(), ShenronShadowCloneParticle.ShardFactory::new);
        event.registerSpriteSet(ModParticles.PHASE3_CLONE.get(), ShenronPhase3CloneParticle.Factory::new);
        event.registerSpriteSet(ModParticles.SHENRON_SWORD_SPARK.get(), ShenronGiantSwordParticle.SparkFactory::new);
        event.registerSpriteSet(ModParticles.SHENRON_SWORD_IMPACT.get(), ShenronGiantSwordParticle.ImpactFactory::new);
    }
}
