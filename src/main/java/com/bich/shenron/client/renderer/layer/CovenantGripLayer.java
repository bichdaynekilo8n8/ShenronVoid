package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.CovenantSwordRenderer;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.CovenantTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;


/** Reads the final Gecko transforms during the ritual's normal entity render. */
public final class CovenantGripLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final DeferredBoneRender deferred;

    public CovenantGripLayer(GeoRenderer<ShenronBossEntity> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }

    @Override
    public void renderForBone(PoseStack pose, ShenronBossEntity boss, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (!CinematicRenderPipeline.mainView()) return;
        CovenantSwordRenderer.captureGrip(boss, pose, bone, partial);
        if (!boss.isCovenantSummoning()) return;
        if (!"head".equals(bone.getName())) return;
        double age = boss.covenantAge(partial);
        double glow = CovenantTimeline.envelope(age, CovenantTimeline.EMERGE + 17, CovenantTimeline.EMERGE + 37,
                CovenantTimeline.SILENCE + 4, CovenantTimeline.END);
        if (glow <= 0) return;
        pose.pushPose();
        RenderUtil.translateToPivotPoint(pose, bone);
        deferred.enqueue(pose, stack -> {
            for (int side : new int[]{-1, 1}) {
                var point = SkillMeshes.socket(stack, side * .125, .258, -.26);
                SkillMeshes.model(Asset.INHERITED_CORE, new SkillMeshes.Key(boss.getUUID(), 0, side),
                        point, boss.getLookAngle(), .054, .021, .022, glow, age, Priority.BODY);
            }
        });
        pose.popPose();
    }
}
