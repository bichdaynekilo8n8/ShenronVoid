package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class SculkSpawnRenderer extends GeoEntityRenderer<SculkSpawn> {
   public SculkSpawnRenderer(Context context) {
      super(context, new DefaultedEntityGeoModel<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "sculk_spawn"), true));
      this.shadowRadius = 0.5F;
      this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
   }

   protected float getDeathMaxRotation(SculkSpawn animatable) {
      return 0.0F;
   }
}
