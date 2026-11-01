package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/**
 * Renders the existing 3D sword IN Shenron's animated right hand, instead of
 * giving it an unrelated world-space path. The sword entity only syncs cast
 * progress and owner ID; it never has a second client-side mesh.
 *
 * The right_item bone is a child of right_hand in both of Shenron's rigs.
 * All sword motion is evaluated here: the separate sword entity renderer is
 * deliberately invisible, so animating its GeoModel cannot move this mesh.
 * Every rotation happens BEFORE the fixed grip translation, about the fist.
 */
public final class ShenronHeldSwordLayer extends GeoRenderLayer<ShenronBossEntity> {
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "geo/entity/shenron_giant_sword.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/shenron_giant_sword.png");
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/shenron_giant_sword_glowmask.png");
    private static final ShenronGiantSwordGeoModel SWORD_MODEL = new ShenronGiantSwordGeoModel();
    private static final int FULL_BRIGHT = 0xF000F0;

    public ShenronHeldSwordLayer(GeoRenderer<ShenronBossEntity> renderer) {
        super(renderer);
    }

    @Override
    public void renderForBone(PoseStack poseStack, ShenronBossEntity boss, GeoBone bone,
                              RenderType renderType, MultiBufferSource bufferSource,
                              VertexConsumer buffer, float partialTick,
                              int packedLight, int packedOverlay) {
        if (!"right_item".equals(bone.getName()) || !boss.isAlive()
                || boss.isDeathCinematic()) return;

        ShenronGiantSwordEntity sword = null;
        for (ShenronGiantSwordEntity candidate : boss.level().getEntitiesOfClass(
                ShenronGiantSwordEntity.class, boss.getBoundingBox().inflate(5.0D),
                e -> e.getCasterId() == boss.getId() && !e.isRemoved())) {
            sword = candidate;
            break;
        }
        if (sword == null) return;

        float time = sword.getCastElapsed() + (sword.isImpacted() ? 0.0F : partialTick);
        float formation = smoothStep(time / 62.0F);
        float dissolve = sword.isImpacted()
                ? 1.0F - smoothStep((sword.getAftermathAge() + partialTick)
                        / ShenronGiantSwordEntity.AFTERMATH_TICKS) : 1.0F;
        // At full size the 107-pixel blade is roughly 6.5 blocks tall with
        // Shenron's 1.2x model scale; the handle remains inside the same fist.
        float scale = 0.82F * (0.12F + 0.88F * formation)
                * (0.18F + 0.82F * dissolve);
        if (scale <= 0.001F) return;

        poseStack.pushPose();
        // GeckoLib has already applied all parent-bone transforms. Move from
        // the current right_item origin to its pivot, then draw in that space.
        RenderUtil.translateToPivotPoint(poseStack, bone);

        // The calibrated -84 degree grip makes the blade face skyward in the
        // inverted GeckoLib hand basis. The BOSS animation already rotates
        // shoulder, elbow, wrist and torso through the full overhead cleave.
        // A second 180-degree rotation HERE would spin the blade off-axis!
        // First align its broad face, then add only a small forward correction
        // while the animated arm performs the actual vertical downstroke.
        // Never translate along the blade after this rotation: the pommel
        // stays attached to the hand even while Shenron is airborne.
        float lockedAge = Mth.clamp(time - (ShenronGiantSwordEntity.CAST_TICKS
                - ShenronGiantSwordEntity.SWING_TICKS), 0.0F, 20.0F);
        float alignment = smoothStep(lockedAge / 4.0F);
        float cleave = smoothStep((lockedAge - 4.0F) / 15.0F);
        float chargeTremor = sword.isLocked() || sword.isImpacted() ? 0.0F
                : 0.65F * (float) Math.sin(time * 0.13F);
        poseStack.mulPose(Axis.YP.rotationDegrees(12.0F * (1.0F - alignment)));
        poseStack.mulPose(Axis.XP.rotationDegrees(-84.0F - 12.0F * cleave + chargeTremor));
        poseStack.scale(scale, scale, scale);
        // Grip point at y=-20 pixels in the geo hilt (spans -31..-8 pixels).
        poseStack.translate(0.0D, 1.25D, 0.0D);

        BakedGeoModel bakedSword = SWORD_MODEL.getBakedModel(MODEL);
        RenderType body = RenderType.entityTranslucent(TEXTURE);
        int opacity = Mth.clamp(Math.round((0.28F + 0.72F * formation)
                * dissolve * 255.0F), 0, 255);
        int bodyColor = (opacity << 24) | 0xFFFFFF;
        getRenderer().reRender(bakedSword, poseStack, bufferSource, boss,
                body, bufferSource.getBuffer(body), partialTick,
                FULL_BRIGHT, packedOverlay, bodyColor);

        RenderType emissive = RenderType.entityTranslucentEmissive(GLOW);
        int alpha = Math.round((0.58F + 0.22F * (float) Math.sin(time * 0.12F))
                * dissolve * 255.0F);
        int glowColor = (Mth.clamp(alpha, 0, 255) << 24) | 0xEDF5FF;
        getRenderer().reRender(bakedSword, poseStack, bufferSource, boss,
                emissive, bufferSource.getBuffer(emissive), partialTick,
                FULL_BRIGHT, packedOverlay, glowColor);
        poseStack.popPose();
    }

    private static float smoothStep(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
