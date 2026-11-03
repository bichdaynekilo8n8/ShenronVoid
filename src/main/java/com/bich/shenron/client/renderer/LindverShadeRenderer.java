package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverShadeGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import software.bernie.geckolib.util.Color;
import com.bich.shenron.entity.LindverShadeEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Full Lindver silhouette for the skill's two/four shadow cross-dashes. */
public final class LindverShadeRenderer extends GeoEntityRenderer<LindverShadeEntity> {
    public LindverShadeRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverShadeGeoModel());
        this.shadowRadius = 0.0F;
    }

    @Override
    public RenderType getRenderType(LindverShadeEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        return entity.isShadow() ? RenderType.entityTranslucent(texture)
                : RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public Color getRenderColor(LindverShadeEntity entity, float partialTick, int packedLight) {
        if (entity.isTrap()) {
            int alpha = 155 + (int)(25 * Math.sin((entity.tickCount + partialTick) * 0.25D));
            return entity.getTrapRemainingTicks() <= 20 ? Color.ofRGBA(235, 85, 150, alpha + 30)
                    : Color.ofRGBA(160, 105, 230, alpha);
        }
        return entity.isShadow() ? Color.ofRGBA(162, 110, 225, 155)
                : Color.ofRGBA(220, 200, 255, 255);
    }

    @Override
    public void render(LindverShadeEntity entity, float yaw, float partialTick,
                       PoseStack poses, MultiBufferSource buffers, int light) {
        poses.pushPose();
        float scale = entity.getChainScale();
        poses.scale(scale, scale, scale);
        super.render(entity, yaw, partialTick, poses, buffers, light);
        poses.popPose();
    }

    @Override
    public boolean shouldRender(LindverShadeEntity entity, Frustum frustum,
                                double x, double y, double z) {
        return super.shouldRender(entity, frustum, x, y, z)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
