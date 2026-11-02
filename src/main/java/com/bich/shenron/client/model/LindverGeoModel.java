package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.animation.AnimationState;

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
        var leftClaw = getAnimationProcessor().getBone("LeftClaw_Root");
        if (leftClaw == null) return;
        int stage = entity.isDeadOrDying() ? 0 : entity.getClawStage();
        // Scale the ACTUAL claw mesh at the wrist. Reset every frame when the
        // skill ends so model state cannot stick across renders or reloads.
        float enlargement = stage == 0 ? 1.0F : stage == 4 ? 2.05F : 1.8F;
        leftClaw.setScaleX(enlargement);
        leftClaw.setScaleY(enlargement);
        leftClaw.setScaleZ(enlargement);
    }
}
