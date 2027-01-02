package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

import java.util.EnumMap;

/** Guardian-only art on the existing depth-tested cinematic material. */
final class GuardianVfxMaterial {
    private static final EnumMap<GuardianReferenceVfx.Style, EnumMap<GuardianReferenceVfx.Shape, RenderType>> TYPES =
            new EnumMap<>(GuardianReferenceVfx.Style.class);
    static final RenderType DRAGON_FRAGMENT =
            CinematicMaterials.glow(GuardianModels.id("textures/vfx/guardian/eternity_fragment.png"));

    private GuardianVfxMaterial() {}

    static RenderType type(GuardianReferenceVfx.Look look) {
        return TYPES.computeIfAbsent(look.style(), ignored -> new EnumMap<>(GuardianReferenceVfx.Shape.class))
                .computeIfAbsent(look.shape(), ignored -> create(look));
    }

    private static RenderType create(GuardianReferenceVfx.Look look) {
        String family = switch (look.style()) {
            case SCULK -> "abyssal";
            case WITHER -> "ruin";
            case DRAGON -> "eternity";
        };
        String layer = switch (look.shape()) {
            case BEAM, THREAD -> "beam";
            case BOLT -> "bolt";
            case BLADE -> "blade";
            case WARNING -> "seal";
            case WAVE -> "wave";
            case IMPACT, CORE -> "heart";
            case CLOUD -> "veil";
            case TRAIL -> throw new IllegalArgumentException("Trails use the particle renderer");
        };
        var map = GuardianModels.id("textures/vfx/guardian/" + family + "_" + layer + ".png");
        return look.shape() == GuardianReferenceVfx.Shape.CLOUD
                ? VfxMaterialRegistry.SOFT_SMOKE.type(map, VertexFormat.Mode.QUADS)
                : CinematicMaterials.glow(map);
    }
}
