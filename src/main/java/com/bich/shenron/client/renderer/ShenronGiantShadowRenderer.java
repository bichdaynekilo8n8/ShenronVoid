package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGiantShadowModel;
import com.bich.shenron.client.renderer.layer.ShenronGiantShadowSwordLayer;
import com.bich.shenron.client.renderer.layer.DeferredBoneRender;
import com.bich.shenron.combat.ShenronShadowRules;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.Color;

/** Absolute 18.0 model scale (15 times Shenron's usual renderer scale of 1.2). */
public final class ShenronGiantShadowRenderer extends GeoEntityRenderer<ShenronGiantShadowEntity> {
    private final DeferredBoneRender deferredBoneRender = new DeferredBoneRender();
    public ShenronGiantShadowRenderer(EntityRendererProvider.Context context) {
        super(context, new ShenronGiantShadowModel());
        withScale(ShenronShadowRules.GIANT_SCALE, ShenronShadowRules.GIANT_SCALE);
        shadowRadius = 0;
        addRenderLayer(new ShenronGiantShadowSwordLayer(this, deferredBoneRender));
    }
    @Override public RenderType getRenderType(ShenronGiantShadowEntity entity, ResourceLocation texture,
                                               MultiBufferSource buffers, float partial) {
        return RenderType.entityTranslucent(texture);
    }
    @Override public Color getRenderColor(ShenronGiantShadowEntity entity, float partial, int light) {
        return Color.ofRGBA(255, 255, 255, Math.round(255 * Math.min(1F, entity.opacity(partial) * 2F)));
    }
    @Override public void render(ShenronGiantShadowEntity entity,float yaw,float partial,
            com.mojang.blaze3d.vertex.PoseStack stack,MultiBufferSource buffers,int light){
        MultiBufferSource faded = ShadowOpacity.translucent(buffers);
        deferredBoneRender.beginFrame();
        try {
            super.render(entity,yaw,partial,stack,faded,light);
        } catch (RuntimeException | Error exception) {
            deferredBoneRender.discard();
            throw exception;
        }
        deferredBoneRender.flush();
    }
    @Override public boolean shouldRender(ShenronGiantShadowEntity entity, Frustum frustum,
                                           double x, double y, double z) {
        // Include the raised sword as well as the 35-block-tall body.
        return entity.shouldRenderAtSqrDistance(entity.distanceToSqr(x, y, z))
                && frustum.isVisible(entity.getBoundingBox().inflate(160));
    }
    @Override protected void applyRotations(ShenronGiantShadowEntity entity,
            com.mojang.blaze3d.vertex.PoseStack stack,float age,float yaw,float partial,float nativeScale) {
        super.applyRotations(entity,stack,age,entity.getYRot(),partial,nativeScale);
    }

}
