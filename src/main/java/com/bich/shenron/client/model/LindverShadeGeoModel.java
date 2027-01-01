package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverShadeEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Shadows reuse the real Lindver mesh, texture and source animations. */
public final class LindverShadeGeoModel extends GeoModel<LindverShadeEntity> {
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "geo/entity/lindver.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/lindver.png");
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "animations/entity/lindver.animation.json");

    @Override
    @Deprecated
    public ResourceLocation getModelResource(LindverShadeEntity entity) { return GEO; }

    @Override
    @Deprecated
    public ResourceLocation getTextureResource(LindverShadeEntity entity) { return TEXTURE; }

    @Override
    public ResourceLocation getAnimationResource(LindverShadeEntity entity) { return ANIMATION; }
}
