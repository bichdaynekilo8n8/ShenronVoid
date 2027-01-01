package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class GasCanisterItemModel extends GeoModel<GasCanisterItem> {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/gas_canister.geo.json");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/gas_canister.png");

   @Deprecated
   public ResourceLocation getModelResource(GasCanisterItem animatable) {
      return MODEL;
   }

   @Deprecated
   public ResourceLocation getTextureResource(GasCanisterItem animatable) {
      return TEXTURE;
   }

   public ResourceLocation getAnimationResource(GasCanisterItem animatable) {
      return null;
   }
}
