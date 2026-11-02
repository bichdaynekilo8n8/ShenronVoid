package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverShadeGeoModel;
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
    public boolean shouldRender(LindverShadeEntity entity, Frustum frustum,
                                double x, double y, double z) {
        return super.shouldRender(entity, frustum, x, y, z)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
