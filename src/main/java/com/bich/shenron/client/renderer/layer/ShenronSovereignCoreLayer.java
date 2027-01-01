package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.animation.ShenronSovereignDeathPose;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShenronCinematicVfx;
import com.bich.shenron.client.renderer.ShenronSovereignDeathRenderer;
import com.bich.shenron.client.renderer.ShenronSovereignRenderer;
import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.combat.ShenronCinematicPresentation;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Sends the posed core and each visible armor piece to the cinematic director. */
public final class ShenronSovereignCoreLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final DeferredBoneRender deferred;

    public ShenronSovereignCoreLayer(GeoRenderer<ShenronBossEntity> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }

    @Override
    public void renderForBone(PoseStack stack, ShenronBossEntity boss, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer consumer, float partial, int light, int overlay) {
        boolean dying = ShenronSovereignDeathRenderer.active(boss);
        if (boss.isInvisible() || boss.isDeathLanding() || !CinematicRenderPipeline.mainView()
                || (!boss.shouldRenderSovereign() && !dying)) return;
        boolean rebirth = boss.canRenderRebirth();
        if (boss.isPhaseFiveAwakening() && !rebirth) return;
        String name = bone.getName();
        int slot = ShenronPhase5Rules.armorOrder(name);
        if (slot >= 0 && (dying || rebirth)) {
            float gain;
            if (dying) {
                float tick = ShenronSovereignDeathPose.time(boss, partial);
                float progress = ShenronSovereignDeathPose.progress(boss, tick);
                gain = (.30F * ShenronDeathCinematic.smooth(tick, 20, 80)
                        + .24F * ShenronDeathCinematic.smooth(tick, 440, 515))
                        * (1 - ShenronDeathCinematic.smooth(tick, 540, 660))
                        * ShenronSovereignDeathPose.alpha(name, progress, bone.getPivotY());
            } else {
                gain = ShenronCinematicPresentation.armorGlint(name, boss.getCinematicTicks(partial));
            }
            if (dying && (gain <= 0 || bone.isHidden())) return;
            stack.pushPose();
            try {
                RenderUtil.translateToPivotPoint(stack, bone);
                deferred.enqueue(stack, pose -> ShenronCinematicVfx.armor(boss, slot, SkillMeshes.socket(pose, 0, 0, 0), gain));
            } finally {
                stack.popPose();
            }
            return;
        }
        if (bone.isHidden() || !name.equals("sovereign_core")) return;
        stack.pushPose();
        try {
            RenderUtil.translateToPivotPoint(stack, bone);
            deferred.enqueue(stack, pose -> {
                var point = SkillMeshes.socket(pose, 0, 0, 0);
                if (dying) ShenronSovereignDeathRenderer.captureCore(boss.getUUID(), point);
                if (ShenronCinematicVfx.captures(boss))
                    ShenronCinematicVfx.bone(boss, ShenronCinematicVfx.Socket.CHEST, point);
                else ShenronSovereignRenderer.core(pose, boss.tickCount + partial);
            });
        } finally {
            stack.popPose();
        }
    }
}
