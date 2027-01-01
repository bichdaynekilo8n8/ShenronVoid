package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class LindverEnderDragonShadowModel extends GeoModel<LindverEnderDragonShadowEntity> {
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "geo/entity/lindver_dragon_shadow.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/lindver_dragon_shadow.png");
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "animations/entity/lindver_dragon_shadow.animation.json");

    @Override @Deprecated public ResourceLocation getModelResource(LindverEnderDragonShadowEntity dragon) { return MODEL; }
    @Override @Deprecated public ResourceLocation getTextureResource(LindverEnderDragonShadowEntity dragon) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(LindverEnderDragonShadowEntity dragon) { return ANIMATION; }
}
