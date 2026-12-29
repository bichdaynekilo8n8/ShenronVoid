package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.RelicEnergy;
import net.minecraft.client.Minecraft;

/** Eternity edge refraction and the punishment impact share one scene-color read. */
final class DomainLens {
    private DomainLens() {}

    static void render(float impact) {
        if (!CinematicPost.Film.DOMAIN.enabled(CovenantClientConfig.SHADER_ENHANCEMENTS.get()) || !CovenantClientConfig.REALITY_DISTORTION.get()) return;
        var mc = Minecraft.getInstance();
        var v = DomainClient.view(mc.getTimer().getGameTimeDeltaPartialTick(false));
        boolean eternal = v != null && v.kind() == RelicEnergy.ETERNITY && DomainClient.visuals()
                && DomainClient.quality() > 0;
        float strength = eternal ? (float)(.62 * v.reveal() * v.intensity() * v.power() * v.fade()
                * mc.options.screenEffectScale().get()) : 0;
        if (strength < .005f && impact < .005f) return;
        CinematicPost.apply(CinematicPost.Film.DOMAIN, uniforms -> {
            uniforms.safeGetUniform("Strength").set(strength);
            uniforms.safeGetUniform("Phase").set(eternal ? (float)((v.age() % 480) * Math.TAU / 480) : 0f);
            uniforms.safeGetUniform("Impact").set(impact);
        });
    }
}
