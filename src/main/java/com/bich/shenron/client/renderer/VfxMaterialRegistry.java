package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;

/** Shared world materials. Alpha layers test depth and leave it intact. */
public enum VfxMaterialRegistry {
    ENERGY_CORE("vfx/skills/orb_core", Blend.CUTOUT, 0, Curve.STEADY),
    ENERGY_GLOW("particle/void_pulse_trail", Blend.ALPHA, 13, Curve.FADE),
    EMISSIVE_MASK("misc/white", Blend.ALPHA, 15, Curve.STEADY),
    PLASMA("entity/phase3_beam_plasma", Blend.ALPHA, 13, Curve.PULSE),
    MAGIC_RIBBON("particle/abyss_slash_ribbon", Blend.ALPHA, 12, Curve.FADE),
    LIGHTNING("vfx/gateway/bolt", Blend.ALPHA, 15, Curve.FADE),
    SOFT_SMOKE("particle/abyss_mist_1", Blend.ALPHA, 0, Curve.SMOKE),
    SOUL_ENERGY("particle/soul_wisp_1", Blend.ALPHA, 10, Curve.PULSE),
    COSMIC("sky/betterend/nebula_2", Blend.ALPHA, 8, Curve.PULSE),
    GROUND_DECAL("particle/area_curse_sigil", Blend.ALPHA, 9, Curve.FADE),
    DISTORTION("vfx/gateway/veil", Blend.ALPHA, 6, Curve.FADE),
    PORTAL_SURFACE("effect/celestial_portal", Blend.CUTOUT, 0, Curve.STEADY);

    enum Blend { CUTOUT, ALPHA }
    enum Curve { STEADY, FADE, PULSE, SMOKE }

    private record Key(VfxMaterialRegistry material, ResourceLocation texture, VertexFormat.Mode mode) {}
    private static final LinkedHashMap<Key, RenderType> TYPES = new LinkedHashMap<>(256, .75f, true);
    private static final int MAX_TYPES = 768;

    final ResourceLocation texture;
    private final Blend blend;
    private final int block;
    private final Curve curve;

    VfxMaterialRegistry(String path, Blend blend, int block, Curve curve) {
        texture = path.equals("misc/white") ? ResourceLocation.withDefaultNamespace("textures/misc/white.png")
                : ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/" + path + ".png");
        this.blend = blend;
        this.block = block;
        this.curve = curve;
    }

    RenderType type() {
        return type(texture, VertexFormat.Mode.QUADS);
    }

    boolean writesDepth() { return blend == Blend.CUTOUT; }

    RenderType type(ResourceLocation map, VertexFormat.Mode mode) {
        var key = new Key(this, map, mode);
        var cached = TYPES.get(key);
        if (cached != null) return cached;
        if (TYPES.size() >= MAX_TYPES) TYPES.pollFirstEntry();
        var type = CinematicRenderPipeline.mesh("shenron_vfx_" + name().toLowerCase(java.util.Locale.ROOT),
                map, mode, this == EMISSIVE_MASK, blend == Blend.CUTOUT);
        TYPES.put(key, type);
        return type;
    }

    int light(int sceneLight) {
        int emission = (int) Math.round(block * Math.min(1, CovenantClientConfig.EMISSIVE_INTENSITY.get()));
        return LightTexture.pack(Math.max(LightTexture.block(sceneLight), emission), LightTexture.sky(sceneLight));
    }

    float opacity(double progress) {
        double t = Math.clamp(progress, 0, 1);
        return (float) switch (curve) {
            case STEADY -> 1;
            case FADE -> 1 - t;
            case PULSE -> .78 + .22 * Math.sin(t * Math.TAU);
            case SMOKE -> Math.min(t / .19, 1) * (1 - t);
        };
    }

    static void clear() { TYPES.clear(); }
}
