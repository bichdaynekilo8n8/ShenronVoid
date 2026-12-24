package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.ShenronSovereignRenderer;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Follows the real core joint through the authored full-body animation. */
public final class ShenronSovereignCoreLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final DeferredBoneRender deferred;
    public ShenronSovereignCoreLayer(GeoRenderer<ShenronBossEntity> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }
    @Override
    public void renderForBone(PoseStack stack, ShenronBossEntity boss, GeoBone bone,
                              RenderType type, MultiBufferSource buffers, VertexConsumer consumer,
                              float partial, int light, int overlay) {
        if (bone.isHidden() || !boss.shouldRenderSovereign() || boss.isDeathLanding()
                || boss.isDeathCharging() || boss.isDeathCinematic()) return;
        if(boss.isPhaseFiveAwakening()&&!boss.canRenderRebirth())return;
        float time=boss.isPhaseFiveAwakening()?boss.getCinematicTicks(partial):boss.tickCount+partial;
        float glint=boss.canRenderRebirth()?com.bich.shenron.combat.ShenronCinematicPresentation.armorGlint(bone.getName(),time):0;
        final float fractureLight=glint;
        if(glint>0){
            stack.pushPose();try{
                RenderUtil.translateToPivotPoint(stack,bone);
                deferred.enqueue(stack,pose->ShenronSovereignRenderer.armorLockGlint(pose,buffers,fractureLight));
            }finally{stack.popPose();}
        }
        if(!"sovereign_core".equals(bone.getName()))return;
        stack.pushPose();
        RenderUtil.translateToPivotPoint(stack, bone);
        boolean ritual=boss.isPhaseFiveAwakening();
        deferred.enqueue(stack, pose -> {
            if (!com.bich.shenron.client.renderer.ShenronFinalRageAuraRenderer.core(pose, boss, partial))
                ShenronSovereignRenderer.core(pose,buffers,time,ritual);
        });
        stack.popPose();
    }
}
