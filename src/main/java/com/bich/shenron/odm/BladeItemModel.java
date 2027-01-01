package com.bich.shenron.odm;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class BladeItemModel extends GeoModel<BladeItem> {
   private static final ResourceLocation MODEL_LOADED = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/blade.geo.json");
   private static final ResourceLocation MODEL_EMPTY = ResourceLocation.fromNamespaceAndPath("shenronvoid", "geo/blade.geo.json");
   public static final ResourceLocation TEXTURE_EMPTY = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/emptyblade.png");
   public static final ResourceLocation TEXTURE_FRESH = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/blade.png");
   public static final ResourceLocation TEXTURE_CHIPPED_1 = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/bladechipped1.png");
   public static final ResourceLocation TEXTURE_CHIPPED_2 = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/bladechipped2.png");
   public static final ResourceLocation TEXTURE_CHIPPED_3 = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/bladechipped3.png");
   private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath("shenronvoid", "animations/blade.animation.json");
   private BladeItem.BladeState currentState = BladeItem.BladeState.FRESH;

   @Deprecated
   public ResourceLocation getModelResource(BladeItem animatable) {
      return this.currentState == BladeItem.BladeState.EMPTY ? MODEL_EMPTY : MODEL_LOADED;
   }

   @Deprecated
   public ResourceLocation getTextureResource(BladeItem animatable) {
      return TEXTURE_FRESH;
   }

   public ResourceLocation getAnimationResource(BladeItem animatable) {
      return ANIMATION;
   }

   public void setCurrentState(BladeItem.BladeState state) {
      this.currentState = state;
   }

   public static ResourceLocation getTextureForState(BladeItem.BladeState state) {
      return switch (state) {
         case EMPTY -> TEXTURE_EMPTY;
         case FRESH -> TEXTURE_FRESH;
         case CHIPPED_1 -> TEXTURE_CHIPPED_1;
         case CHIPPED_2 -> TEXTURE_CHIPPED_2;
         case CHIPPED_3 -> TEXTURE_CHIPPED_3;
      };
   }

}
