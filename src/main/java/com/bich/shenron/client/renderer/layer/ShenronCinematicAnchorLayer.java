package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShenronCinematicVfx;
import com.bich.shenron.client.renderer.ShenronCinematicVfx.Socket;
import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Samples the animated chest and hands in the main GeckoLib pass. */
public final class ShenronCinematicAnchorLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    private final DeferredBoneRender deferred;

    public ShenronCinematicAnchorLayer(GeoRenderer<T> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }

    @Override
    public void renderForBone(PoseStack stack, T entity, GeoBone bone, RenderType type, MultiBufferSource buffers,
                              VertexConsumer consumer, float partial, int light, int overlay) {
        if (!CinematicRenderPipeline.mainView() || bone.isHidden() || entity.isInvisible()) return;
        if (entity instanceof LindverEntity lindver) {
            if (!bone.getName().equals("UpperBody") || !(lindver.isLinkedMaterializing() || lindver.isPhaseFourFarewell())) return;
            var owner = lindver.isPhaseFourFarewell()
                    ? ShenronCinematicVfx.farewellOwner(lindver) : lindver.getInvocationOwner();
            if (owner != null && (owner.getInvocationBody() == lindver || owner.getRebirthBody() == lindver))
                capture(stack, bone, owner, Socket.LINDVER, 0, -2.3 / 16);
            return;
        }
        if (!(entity instanceof ShenronBossEntity boss) || !ShenronCinematicVfx.captures(boss)) return;
        switch (bone.getName()) {
            case "chest" -> {
                if (!boss.shouldRenderSovereign()) capture(stack, bone, boss, Socket.CHEST, 2.0 / 16, -3.5 / 16);
            }
            case "head" -> capture(stack, bone, boss, Socket.HEAD, .20, -.21);
            case "body" -> capture(stack, bone, boss, Socket.BACK, .50, .24);
            case "right_shoulder" -> capture(stack, bone, boss, Socket.RIGHT_SHOULDER, 0, .07);
            case "left_shoulder" -> capture(stack, bone, boss, Socket.LEFT_SHOULDER, 0, .07);
            case "right_hand" -> capture(stack, bone, boss, Socket.RIGHT, -.75 / 16, -2.25 / 16);
            case "left_hand" -> capture(stack, bone, boss, Socket.LEFT, -.75 / 16, -2.25 / 16);
            default -> {}
        }
    }

    private void capture(PoseStack stack, GeoBone bone, ShenronBossEntity owner, Socket socket, double y, double z) {
        stack.pushPose();
        try {
            RenderUtil.translateToPivotPoint(stack, bone);
            deferred.enqueue(stack, pose -> ShenronCinematicVfx.bone(owner, socket, SkillMeshes.socket(pose, 0, y, z)));
        } finally {
            stack.popPose();
        }
    }
}
