package com.bich.shenron.odm;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.player.AbstractClientPlayer;
import com.mojang.math.Axis;
import net.minecraft.client.resources.PlayerSkin.Model;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BladeArmRenderer {
   private static final Logger LOGGER = LoggerFactory.getLogger("shenronvoid");
   private static int logCounter = 0;
   public static volatile Vec3 apgFirstPersonHandOffsetMain = null;
   public static volatile Vec3 apgFirstPersonHandOffsetOff = null;

   public static void renderArm(
      PoseStack poseStack,
      MultiBufferSource bufferSource,
      AbstractClientPlayer player,
      InteractionHand hand,
      int combinedLight,
      float animation,
      float partialTick,
      float pitchRotation,
      float rollRotation,
      float yawRotation
   ) {
      boolean isMainHand = hand == InteractionHand.MAIN_HAND;
      boolean mainIsRight = player.getMainArm() == HumanoidArm.RIGHT;
      boolean isRightHand = isMainHand ? mainIsRight : !mainIsRight;
      float side = isRightHand ? 1.0F : -1.0F;
      ResourceLocation skinTexture = player.getSkin().texture();
      VertexConsumer buffer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(skinTexture));
      poseStack.pushPose();
      poseStack.translate(0.2F * side, -0.3F, 0.25F);
      poseStack.mulPose(Axis.XP.rotationDegrees(80.0F));
      poseStack.mulPose(Axis.ZP.rotationDegrees(25.0F * side));
      poseStack.mulPose(Axis.YP.rotationDegrees(-30.0F * side));
      if (logCounter < 5) {
         LOGGER.info("Arm render: hand={}, pitch={}, roll={}, yaw={}", new Object[]{hand, pitchRotation, rollRotation, yawRotation});
         logCounter++;
      }

      renderArmBox(buffer, poseStack.last().pose(), combinedLight, 0.16F, 0.85F, isRightHand);
      Item held = player.getItemInHand(hand).getItem();
      boolean holdingGrip = held == OdmItems.BLADE.get() || held == OdmItems.APG_GUN.get();
      renderClothingSleeve(poseStack, bufferSource, player, combinedLight, isRightHand, !holdingGrip);
      poseStack.popPose();
   }

   public static void renderArm(
      PoseStack poseStack, MultiBufferSource bufferSource, AbstractClientPlayer player, InteractionHand hand, int combinedLight, float animation, float partialTick
   ) {
      renderArm(poseStack, bufferSource, player, hand, combinedLight, animation, partialTick, 0.0F, 0.0F, 0.0F);
   }

   private static void renderClothingSleeve(PoseStack poseStack, MultiBufferSource buffers, AbstractClientPlayer player, int light, boolean isRightHand, boolean includeCloak) {
      boolean slim = player.getSkin().model() == Model.SLIM;
      float widthPx = slim ? 3.0F : 4.0F;
      float centerXPx = (isRightHand ? -1.0F : 1.0F) * (slim ? 0.5F : 1.0F);
      float widthScale = 0.16F / (widthPx / 16.0F);
      float lengthScale = 1.1333333F;
      poseStack.pushPose();
      poseStack.scale(widthScale, lengthScale, widthScale);
      poseStack.translate(-centerXPx / 16.0F, -0.625F, 0.0F);
      var renderer = (net.minecraft.client.renderer.entity.player.PlayerRenderer)net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
      if (isRightHand) renderer.renderRightHand(poseStack, buffers, light, player);
      else renderer.renderLeftHand(poseStack, buffers, light, player);
      poseStack.popPose();
   }

   private static void renderArmBox(VertexConsumer buffer, Matrix4f matrix, int light, float size, float length, boolean isRightArm) {
      float half = size / 2.0F;
      float u1 = isRightArm ? 0.6875F : 0.5625F;
      float v1 = isRightArm ? 0.3125F : 0.8125F;
      float u2 = u1 + 0.0625F;
      float v2 = v1 + 0.1875F;
      quad(buffer, matrix, light, -half, 0.0F, -half, half, 0.0F, -half, half, -length, -half, -half, -length, -half, u1, v1, u2, v2);
      quad(buffer, matrix, light, half, 0.0F, half, -half, 0.0F, half, -half, -length, half, half, -length, half, u1, v1, u2, v2);
      quad(buffer, matrix, light, half, 0.0F, -half, half, 0.0F, half, half, -length, half, half, -length, -half, u1, v1, u2, v2);
      quad(buffer, matrix, light, -half, 0.0F, half, -half, 0.0F, -half, -half, -length, -half, -half, -length, half, u1, v1, u2, v2);
      quad(buffer, matrix, light, -half, 0.0F, -half, half, 0.0F, -half, half, 0.0F, half, -half, 0.0F, half, u1, v1, u2, v1 + 0.0625F);
      quad(buffer, matrix, light, -half, -length, half, half, -length, half, half, -length, -half, -half, -length, -half, u1, v1, u2, v1 + 0.0625F);
   }

   private static void quad(
      VertexConsumer buffer,
      Matrix4f matrix,
      int light,
      float x1,
      float y1,
      float z1,
      float x2,
      float y2,
      float z2,
      float x3,
      float y3,
      float z3,
      float x4,
      float y4,
      float z4,
      float u1,
      float v1,
      float u2,
      float v2
   ) {
      vertex(buffer, matrix, x1, y1, z1, u1, v1, light);
      vertex(buffer, matrix, x2, y2, z2, u2, v1, light);
      vertex(buffer, matrix, x3, y3, z3, u2, v2, light);
      vertex(buffer, matrix, x4, y4, z4, u1, v2, light);
   }

   private static void vertex(VertexConsumer buffer, Matrix4f matrix, float x, float y, float z, float u, float v, int light) {
      buffer.addVertex(matrix, x, y, z)
         .setColor(255, 255, 255, 255)
         .setUv(u, v)
         .setOverlay(OverlayTexture.NO_OVERLAY)
         .setLight(light)
         .setNormal(0.0F, 1.0F, 0.0F);
   }
}
