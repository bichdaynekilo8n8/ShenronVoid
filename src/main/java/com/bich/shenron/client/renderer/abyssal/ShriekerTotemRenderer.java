package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class ShriekerTotemRenderer extends GeoEntityRenderer<ShriekerTotem> {
   public ShriekerTotemRenderer(Context context) {
      super(context, new DefaultedEntityGeoModel<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "shrieker_totem")));
      this.shadowRadius = 0.6F;
      this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
   }

   protected float getDeathMaxRotation(ShriekerTotem animatable) {
      return 0.0F;
   }
}
