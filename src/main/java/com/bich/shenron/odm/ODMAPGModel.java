package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class ODMAPGModel extends GeoModel<ODMAPGItem> {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/odm_apg.geo.json");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/armor/odm_apg.png");

   @Deprecated
   public ResourceLocation getModelResource(ODMAPGItem animatable) {
      return MODEL;
   }

   @Deprecated
   public ResourceLocation getTextureResource(ODMAPGItem animatable) {
      return TEXTURE;
   }

   public ResourceLocation getAnimationResource(ODMAPGItem animatable) {
      return null;
   }
}
