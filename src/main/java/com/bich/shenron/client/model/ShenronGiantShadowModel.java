package com.bich.shenron.client.model;

import com.bich.shenron.entity.ShenronGiantShadowEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Same sovereign mesh and texture as the real Phase-5 Shenron. */
public final class ShenronGiantShadowModel extends GeoModel<ShenronGiantShadowEntity> {
    private static ResourceLocation resource(String path) {
        return ResourceLocation.fromNamespaceAndPath("shenronvoid", path);
    }
    @Override public ResourceLocation getModelResource(ShenronGiantShadowEntity entity) {
        return resource("geo/entity/shenron_sovereign.geo.json");
    }
    @Override public ResourceLocation getTextureResource(ShenronGiantShadowEntity entity) {
        return resource("textures/entity/shenron_sovereign.png");
    }
    @Override public ResourceLocation getAnimationResource(ShenronGiantShadowEntity entity) {
        return resource("animations/entity/shenron_phase1.animation.json");
    }
    @Override public void setCustomAnimations(ShenronGiantShadowEntity entity,long instanceId,
            software.bernie.geckolib.animation.AnimationState<ShenronGiantShadowEntity> state) {
        super.setCustomAnimations(entity,instanceId,state);
        com.bich.shenron.client.animation.ShenronSwordPoseApplier.apply(this,
                entity.elapsed(state.getPartialTick()),entity.floorPixels(),1);
    }

}
