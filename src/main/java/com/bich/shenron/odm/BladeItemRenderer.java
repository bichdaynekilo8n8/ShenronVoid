package com.bich.shenron.odm;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.mojang.math.Axis;
import net.minecraft.world.item.ItemDisplayContext;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.util.RenderUtil;

public class BladeItemRenderer extends GeoItemRenderer<BladeItem> {
   private record Edge(GeoCube cube, Vector3f heel, Vector3f tip) {}
   private ItemDisplayContext trailView;
   private Edge trailEdge;
   private final BladeItemModel bladeModel = (BladeItemModel)this.model;
   private static final ResourceLocation SPRITE_GRIP = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/odm_grip.png");
   private static final ResourceLocation SPRITE_FRESH = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/odm_blade_and_handle.png");
   private static final ResourceLocation SPRITE_DAMAGED = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/odm_blade_and_handle_damaged.png");
   private static final ResourceLocation SPRITE_BROKEN = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/item/odm_blade_and_handle_broken.png");
   private static final float GRIP_Y = 0.76F;

   public BladeItemRenderer() {
      super(new BladeItemModel());
   }

   public void renderByItem(ItemStack stack, ItemDisplayContext transformType, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
      if (!(stack.getItem() instanceof BladeItem)) {
         super.renderByItem(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);
      } else {
         BladeItem.BladeState state = BladeItem.getVisualBladeState(stack);
         this.bladeModel.setCurrentState(state);
         if (transformType == ItemDisplayContext.GUI) {
            poseStack.popPose();
            poseStack.pushPose();
            this.renderSprite(getSpriteForState(state), poseStack, bufferSource, 15728880);
         } else {
            boolean thirdPerson = transformType == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || transformType == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
            boolean firstPerson = transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || transformType == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
            Entity holder = (Entity)(thirdPerson ? BladeTrailClient.currentHolder() : (firstPerson ? Minecraft.getInstance().player : null));
            boolean rightHand = transformType == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
            boolean reversed = rightHand && holder != null && ODMClient.isReversed(holder.getUUID());
            if (reversed) {
               poseStack.pushPose();
               reverseGrip(poseStack);
            }

            var previousView = trailView;
            trailView = firstPerson || thirdPerson ? transformType : null;
            try {
               this.renderHeld(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay, state);
            } finally {
               trailView = previousView;
               if (reversed) {
                  poseStack.popPose();
               }
            }
         }
      }
   }

   private static void reverseGrip(PoseStack poseStack) {
      poseStack.translate(0.0F, 0.76F, 0.511875F);
      poseStack.mulPose(Axis.XP.rotationDegrees(143.0F));
      poseStack.translate(0.0F, -0.60375F, -0.511875F);
   }

   private void renderHeld(
      ItemStack stack, ItemDisplayContext transformType, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, int packedOverlay, BladeItem.BladeState state
   ) {
      if (state == BladeItem.BladeState.EMPTY && transformType == ItemDisplayContext.FIXED) {
         poseStack.pushPose();
         poseStack.scale(1.9160156F, 1.9160156F, 1.9160156F);
         poseStack.translate(-0.365, 0.11, 0.0);
         super.renderByItem(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);
         poseStack.popPose();
      } else if (state == BladeItem.BladeState.EMPTY && transformType == ItemDisplayContext.GROUND) {
         poseStack.pushPose();
         poseStack.translate(0.0, 0.078, 0.0);
         super.renderByItem(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);
         poseStack.popPose();
      } else {
         super.renderByItem(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);
         if (stack.getItem() instanceof BladeItem && (transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || transformType == ItemDisplayContext.FIRST_PERSON_LEFT_HAND)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
               boolean mainIsRight = mc.player.getMainArm() == HumanoidArm.RIGHT;
               boolean isRightHand = transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
               InteractionHand hand = isRightHand == mainIsRight ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
               float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(false);
               if (ODMClient.isFlying() && !mc.player.isInvisible()) {
                  BladeArmRenderer.renderArm(poseStack, bufferSource, mc.player, hand, packedLight, mc.player.getAttackAnim(partialTick), partialTick);
               }
            }
         }
      }
   }

   @Override public void renderCubesOfBone(PoseStack poses, GeoBone bone, VertexConsumer buffer,
                                           int light, int overlay, int color) {
      if (trailView != null && !bone.isHidden() && bone.getName().equals("group2") && !bone.getCubes().isEmpty()
            && currentItemStack != null && BladeItem.isLoaded(currentItemStack)) {
         boolean first = trailView.firstPerson();
         boolean right = trailView == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || trailView == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
         var entity = first ? Minecraft.getInstance().player : BladeTrailClient.currentHolder();
         var arm = right ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
         if (BladeTrailClient.swinging(entity, arm)) {
            var cube = bone.getCubes().getFirst();
            if (trailEdge == null || trailEdge.cube() != cube) trailEdge = edge(cube);
            poses.pushPose();
            try {
               RenderUtil.translateToPivotPoint(poses, cube);
               RenderUtil.rotateMatrixAroundCube(poses, cube);
               RenderUtil.translateAwayFromPivotPoint(poses, cube);
               BladeTrailClient.sample(entity, arm, poses.last().pose(), trailEdge.heel(), trailEdge.tip(), first);
            } finally {
               poses.popPose();
            }
         }
      }
      super.renderCubesOfBone(poses, bone, buffer, light, overlay, color);
   }

   private static Edge edge(GeoCube cube) {
      var low = new Vector3f(Float.POSITIVE_INFINITY);
      var high = new Vector3f(Float.NEGATIVE_INFINITY);
      for (var face : cube.quads()) {
         if (face == null) continue;
         for (var vertex : face.vertices()) {
            low.min(vertex.position());
            high.max(vertex.position());
         }
      }
      float centerX = (low.x + high.x) * 0.5F, centerZ = (low.z + high.z) * 0.5F;
      return new Edge(cube, new Vector3f(centerX, low.y, centerZ), new Vector3f(centerX, high.y, centerZ));
   }

   private static ResourceLocation getSpriteForState(BladeItem.BladeState state) {
      return switch (state) {
         case EMPTY -> SPRITE_GRIP;
         case FRESH -> SPRITE_FRESH;
         case CHIPPED_1, CHIPPED_2 -> SPRITE_DAMAGED;
         case CHIPPED_3 -> SPRITE_BROKEN;
      };
   }

   private void renderSprite(ResourceLocation tex, PoseStack poseStack, MultiBufferSource bufferSource, int light) {
      VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(tex));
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

   public void actuallyRender(
      PoseStack poseStack,
      BladeItem animatable,
      BakedGeoModel model,
      RenderType renderType,
      MultiBufferSource bufferSource,
      VertexConsumer buffer,
      boolean isReRender,
      float partialTick,
      int packedLight,
      int packedOverlay,
      int colour
   ) {
      ItemStack stack = this.currentItemStack;
      if (stack != null && stack.getItem() instanceof BladeItem) {
         BladeItem.BladeState state = BladeItem.getVisualBladeState(stack);
         this.bladeModel.setCurrentState(state);
      }

      super.actuallyRender(poseStack, animatable, model, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, colour);
   }

   @Override
   public ResourceLocation getTextureLocation(BladeItem animatable) {
      return this.currentItemStack == null ? BladeItemModel.TEXTURE_FRESH
            : BladeItemModel.getTextureForState(BladeItem.getVisualBladeState(this.currentItemStack));
   }
}
