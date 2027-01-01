package com.bich.shenron.client.model;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Static blade with its origin at the grip. The animated hand drives its pose. */
public final class ShenronGiantSwordGeoModel extends GeoModel<ShenronGiantSwordEntity> {
    public static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "geo/entity/void_sovereign_blade.geo.json");
    public static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/void_sovereign_blade.png");
    public static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/void_sovereign_blade_glowmask.png");
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "animations/void_sovereign_blade.animation.json");

    @Override
    @Deprecated
    public ResourceLocation getModelResource(ShenronGiantSwordEntity entity) { return MODEL; }

    @Override
    @Deprecated
    public ResourceLocation getTextureResource(ShenronGiantSwordEntity entity) { return TEXTURE; }

    @Override
    public ResourceLocation getAnimationResource(ShenronGiantSwordEntity entity) { return ANIMATION; }

}
