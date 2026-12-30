package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.ShenronRestorationSwordEntity;
import com.bich.shenron.combat.ShenronRestorationRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** One depth-tested silver mesh pass per sword. Time, HP and remaining count come from the server. */
public final class ShenronRestorationSwordRenderer extends EntityRenderer<ShenronRestorationSwordEntity> {
    private static final Vec3 HILT = new Vec3(0, ShenronRestorationSwordEntity.HEIGHT, 0);
    private static final int[] SIDES = {-1, 1};
    public ShenronRestorationSwordRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public ResourceLocation getTextureLocation(ShenronRestorationSwordEntity sword) { return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS; }

    @Override public boolean shouldRender(ShenronRestorationSwordEntity sword, Frustum view,
                                          double x, double y, double z) {
        var owner = sword.ownerBoss();
        return owner != null && owner.isRestoring() && sword.distanceToSqr(x,y,z) <= 160*160
                && view.isVisible(sword.getBoundingBox().minmax(owner.getBoundingBox()).inflate(1.8));
    }

    @Override public void render(ShenronRestorationSwordEntity sword, float yaw, float partial,
                                 PoseStack pose, MultiBufferSource buffers, int light) {
        var boss = sword.ownerBoss();
        if (boss == null || !boss.isRestoring() || ShaderPackState.shadowPass()) return;
        double d = entityRenderDispatcher.distanceToSqr(sword);
        int budget = ShenronVisualBudget.segments(d);
        if (budget == 0) return;
        double t = Math.clamp(ShenronRestorationRules.DURATION - boss.restorationRemaining() + partial,
                0, ShenronRestorationRules.DURATION);
        double power = Math.clamp(t / ShenronRestorationRules.DURATION, 0, 1);
        double flare = power * power * power;
        var point = sword.getPosition(partial);
        Vec3 end = boss.getPosition(partial).add(0, boss.getBbHeight() * .52, 0);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(end.x - point.x, end.z - point.z)));
        CovenantSwordRenderer.restoration(pose, buffers, partial, HILT.y, flare);
        pose.popPose();
        SkillMeshes.ground(SkillMeshes.Asset.SILVER_MARK, sword.getUUID(), point.add(0, .042, 0),
                1.62, 1.62, .58 + .4 * flare, t, SkillMeshes.Priority.CUE);
        SkillMeshes.beam(SkillMeshes.Asset.ABSORPTION_FLOW, sword.getUUID(), point.add(HILT), end,
                .096 + .114 * flare, .54 + .4 * flare, t, SkillMeshes.Priority.BODY);
        if (d < 72 * 72) healthBar(sword, pose, buffers);
    }

    private void healthBar(ShenronRestorationSwordEntity sword, PoseStack pose,
                           MultiBufferSource buffers) {
        pose.pushPose();
        pose.translate(0,7.06,0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(.035F,-.035F,.035F);
        float ratio = Math.clamp(sword.getHealth()/Math.max(1,sword.getMaxHealth()),0F,1F);
        String bar = "|".repeat(22);
        float left = -getFont().width(bar) * .5F;
        getFont().drawInBatch(bar, left, -4, 0xff39204f, false, pose.last().pose(),
                buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.translate(0, 0, .04);
        getFont().drawInBatch(bar.substring(0, Math.round(22 * ratio)), left, -4, 0xffab76ff, false,
                pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        String caption = (int)Math.ceil(sword.getHealth()) + " / " + (int)Math.ceil(sword.getMaxHealth());
        getFont().drawInBatch(caption,-getFont().width(caption)/2F,-14,0xfffaf5ff,true,
                pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
