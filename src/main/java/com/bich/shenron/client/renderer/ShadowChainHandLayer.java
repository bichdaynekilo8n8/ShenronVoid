package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Records the animated hand socket while the model pass already evaluates its bones. */
final class ShadowChainHandLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    private final Matrix4f inverse = new Matrix4f();
    private boolean active;
    private Vec3 origin;

    ShadowChainHandLayer(GeoRenderer<T> renderer) { super(renderer); }

    void begin(T entity, float partial, PoseStack stack, boolean active) {
        this.active = active;
        if (active) {
            inverse.set(stack.last().pose()).invert();
            origin = entity.getPosition(partial);
        }
    }

    @Override
    public void renderForBone(PoseStack stack, T entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
        if (!active || !bone.getName().equals("RightHandLocator")) return;
        stack.pushPose();
        try {
            RenderUtil.translateToPivotPoint(stack, bone);
            Vector3f point = stack.last().pose().transformPosition(0, 0, 0, new Vector3f());
            inverse.transformPosition(point);
            LindverShadowChainRenderer.hand(entity.getId(), origin.add(point.x, point.y, point.z));
        } finally {
            stack.popPose();
        }
    }
}
