package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.data.EntityModelData;
import net.minecraft.util.Mth;

/** The extracted, dedicated YSM body/polearm rig, with a GeckoLib controller. */
public final class LindverGeoModel extends GeoModel<LindverEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "geo/entity/lindver.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/lindver.png");
    private static final ResourceLocation ANIMATIONS = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "animations/entity/lindver.animation.json");

    @Override
    public ResourceLocation getModelResource(LindverEntity entity) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(LindverEntity entity) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(LindverEntity entity) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(LindverEntity entity, long instanceId,
                                    AnimationState<LindverEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);
        var head = getAnimationProcessor().getBone("Head_Molang");
        if (head != null) {
            EntityModelData data = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
            boolean freeLook = !entity.isDeadOrDying() && ((!entity.isCombatAnimationActive()
                    && entity.getMovementState() != com.bich.shenron.combat.LindverMovementPolicy.State.SKILL)
                    || entity.getLateSkillPose() == com.bich.shenron.combat.LindverLateSkillRules.AERIAL_ORBIT);
            // Dedicated empty Molang bone: never overwrite authored Head keyframes.
            head.setRotY(freeLook && data != null
                    ? Mth.clamp(data.netHeadYaw(), -65.0F, 65.0F) * Mth.DEG_TO_RAD : 0.0F);
            head.setRotX(freeLook && data != null
                    ? Mth.clamp(data.headPitch(), -30.0F, 30.0F) * Mth.DEG_TO_RAD : 0.0F);
        }
        // Aim the complete authored firing stance along the fixed server elevation.
        var root = getAnimationProcessor().getBone("Root_Molang");
        if (root != null) {
            var direction = entity.getUltimateLaserDirection();
            root.setRotX(entity.getUltimateLaserPhase() != 0 && !entity.isDeadOrDying()
                    ? (float) -Math.asin(Mth.clamp(direction.y, -1.0F, 1.0F)) : 0.0F);
        }
        var leftClaw = getAnimationProcessor().getBone("LeftClaw_Root");
        if (leftClaw == null) return;
        // Scale the ACTUAL claw mesh at the wrist. Reset every frame when the
        // skill ends so model state cannot stick across renders or reloads.
        float enlargement = entity.isDeadOrDying() ? 1.0F
                : entity.getVisualClawScale((float) animationState.getPartialTick());
        leftClaw.setScaleX(enlargement);
        leftClaw.setScaleY(enlargement);
        leftClaw.setScaleZ(enlargement);
    }
}
