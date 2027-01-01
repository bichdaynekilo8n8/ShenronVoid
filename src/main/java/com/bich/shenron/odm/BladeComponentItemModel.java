package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class BladeComponentItemModel extends GeoModel<BladeComponentItem> {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/bladeitem.geo.json");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/bladeitem.png");
   private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath("shenronvoid", "animations/blade.animation.json");

   @Deprecated
   public ResourceLocation getModelResource(BladeComponentItem animatable) {
      return MODEL;
   }

   @Deprecated
   public ResourceLocation getTextureResource(BladeComponentItem animatable) {
      return TEXTURE;
   }

   public ResourceLocation getAnimationResource(BladeComponentItem animatable) {
      return ANIMATION;
   }
}
