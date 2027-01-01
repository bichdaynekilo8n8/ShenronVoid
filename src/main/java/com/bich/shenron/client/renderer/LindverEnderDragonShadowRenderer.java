package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverEnderDragonShadowModel;
import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.Color;

public final class LindverEnderDragonShadowRenderer extends GeoEntityRenderer<LindverEnderDragonShadowEntity> {
    private static final ResourceLocation MASK = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/lindver_dragon_emissive.png");

    public LindverEnderDragonShadowRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverEnderDragonShadowModel());
        shadowRadius = 0;
        addRenderLayer(new GeoRenderLayer<>(this) {
            @Override
            public void render(PoseStack stack, LindverEnderDragonShadowEntity entity, BakedGeoModel model,
                               RenderType base, MultiBufferSource buffers, VertexConsumer buffer,
                               float partial, int light, int overlay) {
                if (ShaderPackState.shadowPass()) return;
                float opacity = entity.getOpacity(partial);
                if (opacity <= 0) return;
                var type = CinematicMaterials.glow(MASK);
                int color = (int) Math.round(245 * opacity * CinematicMaterials.emission()) << 24 | 0xc5daff;
                getRenderer().reRender(model, stack, buffers, entity, type, buffers.getBuffer(type),
                        partial, CinematicMaterials.emissiveLight(), overlay, color);
            }
        });
    }

    @Override
    public void render(LindverEnderDragonShadowEntity shadow, float yaw, float partial, PoseStack stack,
                       MultiBufferSource buffers, int light) {
        if (ShaderPackState.shadowPass()) return;
        stack.pushPose();
        stack.scale(LindverEnderDragonShadowEntity.VISUAL_SCALE, LindverEnderDragonShadowEntity.VISUAL_SCALE,
                LindverEnderDragonShadowEntity.VISUAL_SCALE);
        try {
            super.render(shadow, yaw, partial, stack, buffers, light);
        } finally {
            stack.popPose();
        }
    }

    @Override
    protected void applyRotations(LindverEnderDragonShadowEntity entity, PoseStack stack, float age,
                                  float yaw, float partial, float scale) {
        stack.mulPose(Axis.YP.rotationDegrees(180 - entity.getYRot()));
        stack.mulPose(Axis.XP.rotationDegrees(-entity.getXRot()));
    }

    @Override
    public RenderType getRenderType(LindverEnderDragonShadowEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partial) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public Color getRenderColor(LindverEnderDragonShadowEntity entity, float partial, int light) {
        return Color.ofRGBA(218, 231, 255, Math.round(255 * entity.getOpacity(partial)));
    }
}
