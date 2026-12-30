package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Buffered entity materials for transient world geometry. All passes read scene depth. */
public final class CinematicMaterials extends RenderType {
    public static final RenderType MIST = VfxMaterialRegistry.SOFT_SMOKE.type();
    static final RenderType NEBULA = VfxMaterialRegistry.COSMIC.type();
    static final ResourceLocation NEBULA_MAP = texture("sky/betterend/nebula_2");
    static final RenderType PORTAL = sheet("portal", "effect/celestial_portal", false);
    static final RenderType PORTAL_SURFACE = VfxMaterialRegistry.PORTAL_SURFACE.type();
    static final RenderType RIBBON = VfxMaterialRegistry.MAGIC_RIBBON.type();
    static final RenderType FLOW = sheet("flow", "particle/void_pulse_trail", true);
    static final RenderType MORPH_DUST = sheet("guardian_morph_dust", "dynamic/guardian_mist/dust", false);
    static final RenderType MORPH_ASH = sheet("guardian_morph_ash", "dynamic/guardian_mist/ash", false);
    static final RenderType MORPH_VAPOR = sheet("guardian_morph_vapor", "dynamic/guardian_mist/vapor", false);
    static final RenderType MORPH_SCATTER = sheet("guardian_morph_scatter", "dynamic/guardian_mist/light", true);
    static final RenderType WAVE = sheet("wave", "particle/area_curse_shockwave", true);
    static final RenderType SIGIL = VfxMaterialRegistry.GROUND_DECAL.type();
    static final RenderType ACCRETION = sheet("accretion", "particle/void_pulse_trail", false);
    static final RenderType VORTEX = sheet("vortex", "entity/sandstorm_silver", false);
    static final RenderType VORTEX_RUNE = sheet("vortex_rune", "particle/shadow_clone_ring", true);
    // Separate from the caller's open telegraph batch. Render-thread use only.
    static final MultiBufferSource.BufferSource SHEETS = MultiBufferSource.immediate(new ByteBufferBuilder(8192));

    private CinematicMaterials() {
        super("shenron_cinematic", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                1536, false, true, () -> {}, () -> {});
    }

    static RenderType sheet(String name, String texture, boolean emissive) {
        return CinematicRenderPipeline.mesh("shenron_cinematic_" + name, texture(texture),
                VertexFormat.Mode.QUADS, emissive, false);
    }

    private static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/" + path + ".png");
    }

    /** Lightmap values for secondary layers, independent of albedo and external pack bloom. */
    enum Profile {
        CLOUD(6, 8), SURFACE(8, 7), PORTAL(12, 7), FLOW(12, 9), SIGNAL(14, 11), MASK(14, 9);

        private final int block, sky;
        Profile(int block, int sky) {
            this.block = block;
            this.sky = sky;
        }

        int light(boolean pack, double emission) {
            if (!pack && this != SURFACE && this != CLOUD) return LightTexture.FULL_BRIGHT;
            int loss = this == MASK || this == FLOW || this == PORTAL
                    ? (int)Math.round(4 * (1 - Math.clamp(emission, 0, 1))) : 0;
            return LightTexture.pack(block - loss, sky);
        }

        int light() { return light(ShaderPackState.active(), emission()); }
    }

    /** Shader packs often treat the vanilla eyes program as an additive unlit surface. */
    public static RenderType glow(ResourceLocation texture) {
        return VfxMaterialRegistry.EMISSIVE_MASK.type(texture, VertexFormat.Mode.QUADS);
    }

    public static int emissiveLight() {
        return Profile.MASK.light();
    }

    public static boolean reduced() {
        return CovenantClientConfig.REDUCED.get() ||
                CovenantClientConfig.VISUAL_QUALITY.get() == CovenantClientConfig.VisualQuality.LOW;
    }

    public static boolean layered() {
        return !reduced() && (CovenantClientConfig.VISUAL_QUALITY.get().canonical().ordinal() >= 2);
    }

    public static boolean cinematic() {
        return !reduced() && CovenantClientConfig.VISUAL_QUALITY.get().canonical() == CovenantClientConfig.VisualQuality.ULTRA;
    }

    public static boolean enhancements() {
        return CovenantClientConfig.SHADER_ENHANCEMENTS.get() == CovenantClientConfig.ShaderEnhancements.AUTO;
    }

    public static double emission() {
        return CovenantClientConfig.EMISSIVE_INTENSITY.get();
    }

    public static double atmosphere() {
        return CovenantClientConfig.ATMOSPHERE_INTENSITY.get();
    }

    public static int reserveParticles(ClientLevel level, int desired) {
        return ShenronVisualBudget.reserveParticles(level, desired, false);
    }

    static void clearBudget() {
        VfxMaterialRegistry.clear();
        ShenronVisualBudget.clear();
    }
}
