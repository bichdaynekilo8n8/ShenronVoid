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

/** Full Lindver silhouette for the skill's two/four shadow cross-dashes. */
public final class LindverShadeRenderer extends LindverRigRenderer<LindverShadeEntity> {
    private final LindverRigSockets<LindverShadeEntity> rigSockets = new LindverRigSockets<>(this);

    public LindverShadeRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverShadeGeoModel());
        this.shadowRadius = 0.0F;
        addRenderLayer(rigSockets);
    }

    @Override
    public RenderType getRenderType(LindverShadeEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public Color getRenderColor(LindverShadeEntity entity, float partialTick, int packedLight) {
        return Color.ofRGBA(132, 154, 194, 222);
    }

    @Override
    public void render(LindverShadeEntity entity, float yaw, float partialTick,
                       PoseStack poses, MultiBufferSource buffers, int light) {
        if (entity.isTrap()) return;
        poses.pushPose();
        rigSockets.begin(entity, partialTick, poses);
        float scale = entity.getChainScale();
        poses.scale(scale, scale, scale);
        try {
            super.render(entity, yaw, partialTick, poses, ShadowOpacity.translucent(buffers), light);
        } finally {
            rigSockets.end();
            poses.popPose();
        }
    }

    @Override
    public boolean shouldRender(LindverShadeEntity entity, Frustum frustum,
                                double x, double y, double z) {
        return super.shouldRender(entity, frustum, x, y, z)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
