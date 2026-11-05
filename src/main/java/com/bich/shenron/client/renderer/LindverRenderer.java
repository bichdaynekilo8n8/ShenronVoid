package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverGeoModel;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.Color;

/** Render only Lindver as the winged Ender-themed figure, never vanilla Wardens. */
public final class LindverRenderer extends GeoEntityRenderer<LindverEntity> {
    public LindverRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverGeoModel());
        this.shadowRadius = 0.8F;
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.LindverFarewellLayer(this));
    }

    @Override
    protected void applyRotations(LindverEntity entity, PoseStack poseStack,
                                  float ageInTicks, float yaw, float partialTick, float scale) {
        if (entity.getUltimateLaserPhase() != 0 && !entity.isDeadOrDying()) {
            var direction = entity.getVisualUltimateLaserDirection(partialTick);
            float aimYaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - aimYaw));
            return;
        }
        if (entity.isPhaseFourFarewell()) {
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - yaw));
            return;
        }
        super.applyRotations(entity, poseStack, ageInTicks, yaw, partialTick, scale);
    }

    @Override
    public RenderType getRenderType(LindverEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        // Materialization needs real alpha; normal combat keeps crisp cutout edges.
        return (entity.isPhaseFiveShadow() || entity.isSummoning() || entity.isPhaseFourFarewell())
                ? RenderType.entityTranslucent(texture)
                : RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public Color getRenderColor(LindverEntity entity, float partialTick, int packedLight) {
        if (entity.isPhaseFiveUltimateShadow()) return Color.ofRGBA(70, 38, 110, 128);
        if (entity.isPhaseFiveShadow()) {
            // Real GeckoLib animations, spectral violet tint and true 58% opacity.
            int alpha = Math.round(145.0F + 12.0F *
                    (float) Math.sin((entity.tickCount + partialTick) * 0.19F));
            return Color.ofRGBA(103, 65, 152, alpha);
        }
        if (entity.isPhaseFourFarewell()) {
            float opacity = com.bich.shenron.combat.ShenronPhase5Rules.farewellOpacity(
                    entity.getFarewellTicks() + partialTick);
            return Color.ofRGBA(218, 222, 255, Math.round(opacity * 255.0F));
        }
        if (!entity.isSummoning())
            return super.getRenderColor(entity, partialTick, packedLight);
        float progress = entity.getSummonProgress(partialTick);
        progress = progress * progress * (3.0F - 2.0F * progress);
        int alpha = Math.max(8, Math.min(255, Math.round(progress * 255.0F)));
        return Color.ofRGBA(226, 208, 255, alpha);
    }

    @Override
    public void render(
            LindverEntity entity,
            float yaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight
    ) {
        float progress = entity.getSummonProgress(partialTick);

        progress = progress * progress * (3.0F - 2.0F * progress);

        float scale = entity.isSummoning()
                ? 0.72F + 0.28F * progress
                : 1.0F;

        poseStack.pushPose();

        poseStack.scale(scale, scale, scale);

        // Rig audit: face/eyes point toward model -Z; Root has no Y rotation.
        // GeckoLib already applies (180 - bodyYaw). A second 180 here reverses
        // both the face and forward locomotion relative to the server's hit arc.

        super.render(
                entity,
                yaw,
                partialTick,
                poseStack,
                buffers,
                entity.isSummoning() ? 0xF000F0 : packedLight
        );

        poseStack.popPose();
        LindverUltimateLaserRenderer.render(entity, partialTick, poseStack, buffers);
        if (entity.isPhaseFourFarewell())
            ShenronSovereignRenderer.renderFarewell(entity, partialTick, poseStack, buffers);
    }

    @Override
    public boolean shouldRender(LindverEntity entity, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        // Large wings may extend beyond the narrow humanoid collision box.
        return (entity.getUltimateLaserPhase() != 0
                && frustum.isVisible(LindverUltimateLaserRenderer.bounds(entity)))
                || super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
