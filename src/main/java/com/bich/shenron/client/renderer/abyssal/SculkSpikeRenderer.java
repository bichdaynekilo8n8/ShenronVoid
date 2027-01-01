package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

public class SculkSpikeRenderer extends EntityRenderer<SculkSpike> {
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/entity/sculk_spike.png");
   private final SculkSpikeModel model;

   public SculkSpikeRenderer(Context context) {
      super(context);
      this.model = new SculkSpikeModel(context.bakeLayer(WRModelLayers.SCULK_SPIKE));
   }

   public void render(SculkSpike entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
      float progress = entity.getAnimationProgress(partialTicks);
      if (progress > 0.0F) {
         poseStack.pushPose();
         try {
         poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
         poseStack.scale(-1.0F, -1.0F, 1.0F);
         poseStack.translate(0.0, -1.501, 0.0);
         this.model.setupAnim(entity, progress, 0.0F, 0.0F, entity.getYRot(), 0.0F);
         VertexConsumer consumer = buffer.getBuffer(this.model.renderType(TEXTURE));
         this.model.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, -1);
         } finally { poseStack.popPose(); }
      }

      super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
   }

   public ResourceLocation getTextureLocation(SculkSpike entity) {
      return TEXTURE;
   }
}
