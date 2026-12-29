package com.bich.shenron.client.event;

import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** NeoForge entry point for the realm's camera-centered sky. */
public final class UnknownRealmEffects extends DimensionSpecialEffects {
    private final UnknownRealmSky sky = new UnknownRealmSky();

    public static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(UnknownRealm.KEY.location(), new UnknownRealmEffects());
    }

    private UnknownRealmEffects() { super(Float.NaN, false, SkyType.END, true, false); }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
        return color.scale(UnknownRealmAtmosphereConfig.enabled() ? .42 : .15);
    }
    @Override public boolean isFoggyAt(int x, int z) { return false; }

    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partial, PoseStack stack,
                                double x, double y, double z, Matrix4f modelView, Matrix4f projection) {
        return level.dimension().equals(UnknownRealm.KEY);
    }

    @Override
    public void adjustLightmapColors(ClientLevel level, float partial, float darken, float flicker,
                                     float skyLight, int x, int y, Vector3f color) {
        if (!level.dimension().equals(UnknownRealm.KEY) || !UnknownRealmAtmosphereConfig.enabled()) return;
        // Lift unlit masonry on the client lightmap while retaining the existing block-light falloff.
        float shadow = 1 - x / 15F;
        color.add((1 - color.x) * .18F * shadow, (1 - color.y) * .20F * shadow,
                (1 - color.z) * .25F * shadow);
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partial, Matrix4f modelView, Camera camera,
                             Matrix4f projection, boolean isFoggy, Runnable setupFog) {
        var quality = selectedQuality();
        if (!level.dimension().equals(UnknownRealm.KEY)) return false;
        if (ShaderPackState.shadowPass() || quality == UnknownRealmAtmosphereConfig.Quality.OFF) return true;
        sky.selectQuality(quality);
        setupFog.run();
        if (!isFoggy && UnknownRealmAtmosphere.clearView(camera) && !CinematicRenderPipeline.lateRealmSky()) {
            sky.render(level.getGameTime(), partial, modelView);
        }
        return true;
    }

    public void renderResolvedSky(ClientLevel level, float partial, Matrix4f modelView, Camera camera) {
        if (level.dimension() != UnknownRealm.KEY || !CinematicRenderPipeline.lateRealmSky()
                || !UnknownRealmAtmosphere.clearView(camera) || !UnknownRealmAtmosphereConfig.enabled()) return;
        sky.selectQuality(selectedQuality());
        sky.render(level.getGameTime(), partial, modelView);
    }

    void renderVeil(Matrix4f modelView, float opacity) {
        if (ShaderPackState.shadowPass() || !UnknownRealmAtmosphereConfig.enabled()) return;
        sky.selectQuality(selectedQuality());
        sky.renderVeil(modelView, opacity);
    }

    private static UnknownRealmAtmosphereConfig.Quality selectedQuality() {
        var quality = UnknownRealmAtmosphereConfig.quality();
        return quality != UnknownRealmAtmosphereConfig.Quality.OFF && CinematicMaterials.reduced()
                ? UnknownRealmAtmosphereConfig.Quality.LOW : quality;
    }

    void releaseSky() { sky.close(); }
}
