package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Sample the existing held weapon after the model's final animation transforms. */
final class LindverImpaleLayer extends GeoRenderLayer<LindverEntity> {
    private final Matrix4f inverse = new Matrix4f();
    private final Vector3f point = new Vector3f();
    private LindverEntity actor;
    private Vec3 origin;

    LindverImpaleLayer(LindverRenderer renderer) {
        super(renderer);
    }

    void begin(LindverEntity entity, float partial, PoseStack pose) {
        actor = null;
        if (!CinematicRenderPipeline.mainView() || !LindverImpaleRenderer.canSample(entity)) return;
        actor = entity;
        origin = entity.getPosition(partial);
        inverse.set(pose.last().pose()).invert();
    }

    void reset() { actor = null; }

    @Override
    public void renderForBone(PoseStack pose, LindverEntity entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
        if (actor != entity || bone.isHidden() || !bone.getName().equals(LindverWeaponDefinition.ROOT_BONE)) return;
        pose.pushPose();
        try {
            RenderUtil.translateToPivotPoint(pose, bone);
            LindverImpaleRenderer.sample(entity, partial, origin, worldPoint(pose, 0),
                    worldPoint(pose, (float) LindverWeaponDefinition.NATIVE_TIP));
        } finally {
            pose.popPose();
        }
    }

    private Vec3 worldPoint(PoseStack pose, float offset) {
        pose.last().pose().transformPosition(0, offset, 0, point);
        inverse.transformPosition(point);
        return origin.add(point.x, point.y, point.z);
    }
}
