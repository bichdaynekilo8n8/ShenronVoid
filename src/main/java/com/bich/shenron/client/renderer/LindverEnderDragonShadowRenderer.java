package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

/** Vanilla Ender Dragon renderer with Skill 13's explicit 1.2 visual scale. */
public final class LindverEnderDragonShadowRenderer extends EnderDragonRenderer {
    public LindverEnderDragonShadowRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(EnderDragon dragon, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        poseStack.pushPose();
        poseStack.scale(LindverEnderDragonShadowEntity.VISUAL_SCALE,
                LindverEnderDragonShadowEntity.VISUAL_SCALE,
                LindverEnderDragonShadowEntity.VISUAL_SCALE);
        super.render(dragon, yaw, partialTick, poseStack, buffers, packedLight);
        poseStack.popPose();
    }
}
