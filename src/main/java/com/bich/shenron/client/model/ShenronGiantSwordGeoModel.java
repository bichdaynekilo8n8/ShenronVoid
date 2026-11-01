package com.bich.shenron.client.model;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/** Upright model (+Y blade); its last 20 ticks are a vertical forward cleave. */
public final class ShenronGiantSwordGeoModel extends GeoModel<ShenronGiantSwordEntity> {
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "geo/entity/shenron_giant_sword.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/shenron_giant_sword.png");
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "animations/shenron_giant_sword.animation.json");

    @Override
    public ResourceLocation getModelResource(ShenronGiantSwordEntity entity) { return MODEL; }

    @Override
    public ResourceLocation getTextureResource(ShenronGiantSwordEntity entity) { return TEXTURE; }

    @Override
    public ResourceLocation getAnimationResource(ShenronGiantSwordEntity entity) { return ANIMATION; }

    @Override
    public void setCustomAnimations(ShenronGiantSwordEntity entity, long instanceId,
                                    AnimationState<ShenronGiantSwordEntity> state) {
        super.setCustomAnimations(entity, instanceId, state);
        var root = getAnimationProcessor().getBone("root");
        if (root == null) return;

        // The geometry's blade is +Y. A negative X half-turn moves its tip
        // upward -> forward (-local Z) -> downward, in one vertical plane.
        // The renderer maps local -Z to the LOCKED world attack direction.
        float elapsed = entity.isImpacted() ? ShenronGiantSwordEntity.CAST_TICKS
                : entity.getCastElapsed() + (float) state.getPartialTick();
        if (entity.isLocked() || entity.isImpacted()) {
            float eased = ShenronGiantSwordEntity.swingEase(elapsed);
            // Finish at -180 degrees (tip down), not -90 (sword lying flat).
            // Guard world-position is synchronised by SwordEntity.updateCast.
            root.setRotX(-((float) Math.PI) * eased);
        }
    }
}
