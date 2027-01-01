package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;
import com.bich.shenron.client.renderer.CinematicMaterials;


import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class FxRenderer<T extends FxEntity> extends GeoEntityRenderer<T> {
   private final boolean energy;
   @Override
   public void render(T fx, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
      if (fx instanceof SonicWave wave && wave.bladeShape()) return;
      if (fx instanceof LeapMarker marker && marker.gaps() != 0) return;
      if (!energy || !com.bich.shenron.client.renderer.ShaderPackState.shadowPass())
         super.render(fx, yaw, partial, pose, buffers, light);
   }

   public FxRenderer(Context context, String name, boolean energy) {
      super(context, new DefaultedEntityGeoModel(ResourceLocation.fromNamespaceAndPath("shenronvoid", name)));
      this.energy = energy;
      this.shadowRadius = 0.0F;
      if (!energy) {
         this.addRenderLayer(new AutoGlowingGeoLayer(this));
      }
   }

   public RenderType getRenderType(T fx, ResourceLocation texture, MultiBufferSource bufferSource, float partialTick) {
      return this.energy ? CinematicMaterials.glow(texture) : super.getRenderType(fx, texture, bufferSource, partialTick);
   }

   public Color getRenderColor(T fx, float partialTick, int packedLight) {
      if (!energy) return super.getRenderColor(fx, partialTick, packedLight);
      float gain = com.bich.shenron.client.renderer.ShaderPackState.active() ? .76F : 1;
      return Color.ofRGBA(.60F*gain,.97F*gain,.92F*gain,fx.getAlpha(partialTick));
   }

   @Override
   public void preRender(
      PoseStack poseStack,
      T fx,
      BakedGeoModel model,
      MultiBufferSource bufferSource,
      VertexConsumer buffer,
      boolean isReRender,
      float partialTick,
      int packedLight,
      int packedOverlay,
      int renderColor
   ) {
      if (!isReRender) {
         poseStack.mulPose(Axis.YP.rotationDegrees(-fx.getYRot()));
         float pitch = fx.getFxPitch();
         if (pitch != 0.0F) {
            poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
         }

         float xz = fx.getScaleXZ();
         poseStack.scale(xz, fx.getScaleY(), xz);
      }

      super.preRender(poseStack, fx, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, renderColor);
   }

   protected int getBlockLightLevel(T fx, BlockPos pos) {
      return 15;
   }
}
