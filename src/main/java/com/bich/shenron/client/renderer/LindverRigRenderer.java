package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Keeps Lindver's textured membranes attached in the body, shade and emissive passes. */
abstract class LindverRigRenderer<T extends Entity & GeoAnimatable> extends GeoEntityRenderer<T> {
    private final LindverWingMembranes membranes = new LindverWingMembranes();

    LindverRigRenderer(EntityRendererProvider.Context context, GeoModel<T> model) {
        super(context, model);
    }

    @Override
    public void actuallyRender(PoseStack pose, T entity, BakedGeoModel model, RenderType type,
                               MultiBufferSource buffers, VertexConsumer buffer, boolean replay,
                               float partial, int light, int overlay, int color) {
        membranes.begin(model);
        super.actuallyRender(pose, entity, model, type, buffers, buffer, replay, partial, light, overlay, color);
        if (buffer != null) membranes.draw(buffer, light, overlay, color);
    }

    @Override
    public void renderCubesOfBone(PoseStack pose, GeoBone bone, VertexConsumer buffer,
                                 int light, int overlay, int color) {
        if (!membranes.capture(pose, bone)) super.renderCubesOfBone(pose, bone, buffer, light, overlay, color);
    }
}
