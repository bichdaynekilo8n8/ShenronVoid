package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverWeaponDefinition;
import com.bich.shenron.entity.LindverMagicSwordEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Skill 5 uses only Lindver's extracted polearm and original atlas. */
public final class LindverMagicSwordGeoModel extends GeoModel<LindverMagicSwordEntity> {

    @Override @Deprecated public ResourceLocation getModelResource(LindverMagicSwordEntity entity) {
        return LindverWeaponDefinition.MODEL;
    }

    @Override @Deprecated public ResourceLocation getTextureResource(LindverMagicSwordEntity entity) {
        return LindverWeaponDefinition.TEXTURE;
    }

    @Override public ResourceLocation getAnimationResource(LindverMagicSwordEntity entity) {
        return LindverWeaponDefinition.ANIMATIONS;
    }
}
