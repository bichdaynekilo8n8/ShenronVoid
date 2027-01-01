package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class ODMHarnessArmorModel extends GeoModel<ODMHarnessItem> {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/odm_harness.geo.json");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/armor/odm_harness.png");

   @Deprecated
   public ResourceLocation getModelResource(ODMHarnessItem animatable) {
      return MODEL;
   }

   @Deprecated
   public ResourceLocation getTextureResource(ODMHarnessItem animatable) {
      return TEXTURE;
   }

   public ResourceLocation getAnimationResource(ODMHarnessItem animatable) {
      return null;
   }
}
