package com.bich.shenron.odm;

import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import org.joml.Matrix4f;
import software.bernie.geckolib.renderer.GeoItemRenderer;

public class BladeComponentItemRenderer extends GeoItemRenderer<BladeComponentItem> {
   private static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/odm_blade.png");

   public BladeComponentItemRenderer() {
      super(new BladeComponentItemModel());
   }

   public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
      if (displayContext == ItemDisplayContext.GUI) {
         poseStack.popPose();
         poseStack.pushPose();
         this.renderSprite(poseStack, bufferSource, 15728880);
      } else {
         super.renderByItem(stack, displayContext, poseStack, bufferSource, packedLight, packedOverlay);
      }
   }

   private void renderSprite(PoseStack poseStack, MultiBufferSource bufferSource, int light) {
      VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SPRITE));
      Pose pose = poseStack.last();
      Matrix4f matrix = pose.pose();
      float h = 0.5F;
      vc.addVertex(matrix, -h, h, 0.0F)
         .setColor(255, 255, 255, 255)
         .setUv(0.0F, 0.0F)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(pose, 0.0F, 0.0F, 1.0F);
      vc.addVertex(matrix, -h, -h, 0.0F)
         .setColor(255, 255, 255, 255)
         .setUv(0.0F, 1.0F)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(pose, 0.0F, 0.0F, 1.0F);
      vc.addVertex(matrix, h, -h, 0.0F)
         .setColor(255, 255, 255, 255)
         .setUv(1.0F, 1.0F)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(pose, 0.0F, 0.0F, 1.0F);
      vc.addVertex(matrix, h, h, 0.0F)
         .setColor(255, 255, 255, 255)
         .setUv(1.0F, 0.0F)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(pose, 0.0F, 0.0F, 1.0F);
   }
}
