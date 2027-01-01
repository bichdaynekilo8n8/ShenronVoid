package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class ODMGearModel extends GeoModel<ODMGearItem> {
   private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath("shenronvoid", "animations/odmgear.animation.json");

   @Deprecated
   public ResourceLocation getModelResource(ODMGearItem animatable) {
      return OdmItems.id("geo/odmgear.geo.json");
   }

   @Deprecated
   public ResourceLocation getTextureResource(ODMGearItem animatable) {
      return OdmItems.id("textures/armor/odmgear.png");
   }

   public ResourceLocation getAnimationResource(ODMGearItem animatable) {
      return ANIMATION;
   }
}
