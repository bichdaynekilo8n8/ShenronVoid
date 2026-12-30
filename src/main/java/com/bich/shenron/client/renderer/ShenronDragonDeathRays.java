package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;

/**
 * White/silver counterpart to the vanilla Ender Dragon's death rays.
 * Uses Minecraft's own dragonRays and dragonRaysDepth render types.
 * No RenderSystem state is modified or leaked into other GUI/entity passes.
 */
public final class ShenronDragonDeathRays {

    private ShenronDragonDeathRays() {
    }

    public static void render(PoseStack poseStack, MultiBufferSource buffers,
                              float deathTicks) {
        // No bright rays during the fall, rest, or ascent. Rays awaken only
        // when the body has reached its highest point at tick 300 (15 seconds).
        float progress = Mth.clamp((deathTicks - 300.0F) / 100.0F, 0.0F, 1.0F);
        if (progress <= 0.02F || progress >= 1.0F) return;

        var torso = SkillMeshes.socket(poseStack, 0, 0, 0);
        double reach = 1 + 8 * progress;
        double intensity = Math.sin(progress * Math.PI);
        SkillMeshes.model(SkillMeshes.Asset.SILVER_SHARDS, torso, torso, SkillMeshes.FORWARD,
                reach, reach, reach, intensity, deathTicks, SkillMeshes.Priority.BODY);
        SkillMeshes.model(SkillMeshes.Asset.BEAM_CHARGE, torso, torso, SkillMeshes.FORWARD,
                reach * .32, reach * .32, reach * .32, intensity, deathTicks, SkillMeshes.Priority.CUE);
    }
}
