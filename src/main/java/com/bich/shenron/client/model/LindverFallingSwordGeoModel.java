package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverWeaponDefinition;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Skill 6 shares Lindver's original polearm with Skill 5. */
public final class LindverFallingSwordGeoModel extends GeoModel<LindverFallingSwordEntity> {

    @Override @Deprecated public ResourceLocation getModelResource(LindverFallingSwordEntity entity) {
        return LindverWeaponDefinition.MODEL;
    }
    @Override @Deprecated public ResourceLocation getTextureResource(LindverFallingSwordEntity entity) {
        return LindverWeaponDefinition.TEXTURE;
    }
    @Override public ResourceLocation getAnimationResource(LindverFallingSwordEntity entity) {
        return LindverWeaponDefinition.ANIMATIONS;
    }
}
