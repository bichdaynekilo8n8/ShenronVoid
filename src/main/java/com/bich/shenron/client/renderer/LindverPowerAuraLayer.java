package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Samples the same animated pivots used by the wing rig. */
final class LindverPowerAuraLayer extends GeoRenderLayer<LindverEntity> {
    private final Matrix4f inverse = new Matrix4f();
    private Vec3[] wings;
    private LindverEntity caster;

    LindverPowerAuraLayer(LindverRenderer renderer) { super(renderer); }

    void begin(LindverEntity entity, PoseStack pose, boolean active) {
        caster = active ? entity : null;
        wings = active ? new Vec3[10] : null;
        if (active) inverse.set(pose.last().pose()).invert();
    }

    Vec3[] take() {
        Vec3[] result = wings;
        wings = null;
        caster = null;
        return result;
    }

    @Override
    public void renderForBone(PoseStack pose, LindverEntity entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, com.mojang.blaze3d.vertex.VertexConsumer out,
                              float partial, int light, int overlay) {
        if (entity != caster || bone.isHidden()) return;
        int slot = switch (bone.getName()) {
            case "Left_Wing_Root" -> 0;
            case "Left_Wing_1" -> 1;
            case "Left_Wing_2" -> 2;
            case "Left_Wing_2_1" -> 3;
            case "Left_Wing_3_1" -> 4;
            case "Right_Wing_Root" -> 5;
            case "Right_Wing_1" -> 6;
            case "Right_Wing_2" -> 7;
            case "Right_Wing_2_1" -> 8;
            case "Right_Wing_3_1" -> 9;
            default -> -1;
        };
        if (slot < 0) return;
        pose.pushPose();
        try {
            RenderUtil.translateToPivotPoint(pose, bone);
            Vector3f point = pose.last().pose().transformPosition(new Vector3f());
            inverse.transformPosition(point);
            wings[slot] = new Vec3(point.x, point.y, point.z);
        } finally {
            pose.popPose();
        }
    }
}
