package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverGeoModel;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Render only Lindver as the winged Ender-themed figure, never vanilla Wardens. */
public final class LindverRenderer extends GeoEntityRenderer<LindverEntity> {
    public LindverRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverGeoModel());
        this.shadowRadius = 0.8F;
    }

    @Override
    public RenderType getRenderType(LindverEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        // The 512x512 source atlas has transparent edges around wings and hair.
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public boolean shouldRender(LindverEntity entity, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        // Large wings may extend beyond the narrow humanoid collision box.
        return super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
