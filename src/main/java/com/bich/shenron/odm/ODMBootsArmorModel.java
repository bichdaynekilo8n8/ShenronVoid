package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class ODMBootsArmorModel extends GeoModel<ODMBootsItem> {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/odm_boots.geo.json");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/armor/odm_boots.png");

   public ResourceLocation getModelResource(ODMBootsItem animatable) {
      return MODEL;
   }

   public ResourceLocation getTextureResource(ODMBootsItem animatable) {
      return TEXTURE;
   }

   public ResourceLocation getAnimationResource(ODMBootsItem animatable) {
      return null;
   }
}
