package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.LindverEntity;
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

/** Reads the rendered wrist and talon tips after the rig applies its existing claw enlargement. */
final class LindverClawTrailLayer extends GeoRenderLayer<LindverEntity> {
    private final Matrix4f parent = new Matrix4f();
    private final Vector3f scratch = new Vector3f();
    private LindverEntity actor;
    private Vec3 origin;
    private Vec3[] sockets;

    LindverClawTrailLayer(LindverRenderer renderer) { super(renderer); }

    void begin(LindverEntity entity, float partial, PoseStack pose) {
        actor = null;
        sockets = null;
        if (!CinematicRenderPipeline.mainView() || !LindverClawFrenzyRenderer.canSample(entity)) return;
        actor = entity;
        sockets = new Vec3[4];
        origin = entity.getPosition(partial);
        parent.set(pose.last().pose()).invert();
    }

    void finish(float partial) {
        if (actor != null && sockets[0] != null && sockets[1] != null && sockets[2] != null && sockets[3] != null)
            LindverClawFrenzyRenderer.sample(actor, partial, sockets);
        reset();
    }

    void reset() { actor = null; sockets = null; }

    @Override public void renderForBone(PoseStack pose, LindverEntity entity, GeoBone bone, RenderType type,
                                        MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
        if (actor != entity || bone.isHidden()) return;
        int slot = switch (bone.getName()) {
            case "LeftClaw_Root" -> 0;
            case "ysmGlowLeftClaw_Left_2" -> 1;
            case "ysmGlowLeftClaw_Mid_2" -> 2;
            case "ysmGlowLeftClaw_Right_2" -> 3;
            default -> -1;
        };
        if (slot < 0) return;
        pose.pushPose();
        try {
            RenderUtil.translateToPivotPoint(pose, bone);
            // Distal glow geometry extends about 3.3 model pixels beyond the finger pivot.
            pose.last().pose().transformPosition(slot == 0 ? 0 : .05F, slot == 0 ? 0 : -.21F, 0, scratch);
            parent.transformPosition(scratch);
            sockets[slot] = origin.add(scratch.x, scratch.y, scratch.z);
        } finally { pose.popPose(); }
    }
}
