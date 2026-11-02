package com.bich.shenron.client.model;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverMagicSwordEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Skill 5 uses the existing textured 3D sword and its dedicated glow mask. */
public final class LindverMagicSwordGeoModel extends GeoModel<LindverMagicSwordEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "geo/entity/shenron_giant_sword.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/shenron_giant_sword.png");
    private static final ResourceLocation ANIMATIONS = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "animations/shenron_giant_sword.animation.json");

    @Override public ResourceLocation getModelResource(LindverMagicSwordEntity entity) {
        return GEO;
    }

    @Override public ResourceLocation getTextureResource(LindverMagicSwordEntity entity) {
        return TEXTURE;
    }

    @Override public ResourceLocation getAnimationResource(LindverMagicSwordEntity entity) {
        return ANIMATIONS;
    }
}
