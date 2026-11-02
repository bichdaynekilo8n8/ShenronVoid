package com.bich.shenron.client.model;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Reuse the existing giant-sword mesh, texture and glowmask: no new assets. */
public final class LindverFallingSwordGeoModel extends GeoModel<LindverFallingSwordEntity> {
    private static final ResourceLocation MESH = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "geo/entity/shenron_giant_sword.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/shenron_giant_sword.png");
    private static final ResourceLocation ANIMATIONS = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "animations/shenron_giant_sword.animation.json");

    @Override public ResourceLocation getModelResource(LindverFallingSwordEntity entity) {
        return MESH;
    }
    @Override public ResourceLocation getTextureResource(LindverFallingSwordEntity entity) {
        return TEXTURE;
    }
    @Override public ResourceLocation getAnimationResource(LindverFallingSwordEntity entity) {
        return ANIMATIONS;
    }
}
