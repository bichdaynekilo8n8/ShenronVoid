package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

final class ODMTrainingRigRenderer extends GeoItemRenderer<ODMGearItem> {
    ODMTrainingRigRenderer() {
        super(new GeoModel<>() {
            @Override @Deprecated public ResourceLocation getModelResource(ODMGearItem item) { return OdmItems.id("geo/odmgear_item.geo.json"); }
            @Override @Deprecated public ResourceLocation getTextureResource(ODMGearItem item) { return OdmItems.id("textures/armor/odmgear.png"); }
            @Override public ResourceLocation getAnimationResource(ODMGearItem item) { return OdmItems.id("animations/odmgear_item.animation.json"); }
        });
    }
}
