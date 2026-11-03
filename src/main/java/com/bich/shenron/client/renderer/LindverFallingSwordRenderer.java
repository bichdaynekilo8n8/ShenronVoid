package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverFallingSwordGeoModel;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** One downward-pointing 3D sword, growing during a six-second ritual. */
public final class LindverFallingSwordRenderer
        extends GeoEntityRenderer<LindverFallingSwordEntity> {

    public LindverFallingSwordRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverFallingSwordGeoModel());
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    protected void applyRotations(LindverFallingSwordEntity sword, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        // The mesh's blade is +Y. Turn it 180° so the TIP faces the ground.
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
    }

    @Override
    public void render(LindverFallingSwordEntity sword, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        float progress = sword.getChargeProgress(partialTick);
        float ease = progress * progress * (3.0F - 2.0F * progress);
        float scale = 0.14F + (LindverFallingSwordEntity.FULL_SCALE - 0.14F) * ease;
        float fade = 1.0F;
        if (sword.hasImpacted()) {
            // Tip remains embedded while the mesh shrinks into portal smoke.
            fade = Math.max(0.01F, 1.0F - (sword.getDissolveAge() + partialTick) / 18.0F);
            scale *= fade;
        }
        poseStack.pushPose();
        if (sword.hasImpacted())
            poseStack.translate(0.0D,
                    -LindverFallingSwordEntity.BLADE_LENGTH * (1.0F - fade), 0.0D);
        poseStack.scale(scale, scale, scale);
        super.render(sword, yaw, partialTick, poseStack, buffer, packedLight);
        poseStack.popPose();
    }

    @Override
    public RenderType getRenderType(LindverFallingSwordEntity sword, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public boolean shouldRender(LindverFallingSwordEntity sword, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        // A ~9-block blade exceeds the tiny tracker hitbox by a wide margin.
        return sword.shouldRenderAtSqrDistance(sword.distanceToSqr(
                cameraX, cameraY, cameraZ));
    }
}
