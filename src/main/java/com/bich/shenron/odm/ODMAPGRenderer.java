package com.bich.shenron.odm;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin.Model;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public class ODMAPGRenderer extends GeoArmorRenderer<ODMAPGItem> {
   public ODMAPGRenderer() {
      super(new ODMAPGModel());
   }

   protected void applyBoneVisibilityBySlot(EquipmentSlot currentSlot) {
      this.setAllVisible(true);
   }

   public void preRender(
      PoseStack poseStack,
      ODMAPGItem animatable,
      BakedGeoModel model,
      @Nullable MultiBufferSource bufferSource,
      @Nullable VertexConsumer buffer,
      boolean isReRender,
      float partialTick,
      int packedLight,
      int packedOverlay,
      int colour
   ) {
      super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, colour);
      boolean slim = this.currentEntity instanceof AbstractClientPlayer player && player.getSkin().model() == Model.SLIM;
      float scaleX = slim ? 0.75F : 1.0F;
      if (this.rightArm != null) {
         this.rightArm.setScaleX(scaleX);
      }

      if (this.leftArm != null) {
         this.leftArm.setScaleX(scaleX);
      }
      if (this.currentEntity instanceof LivingEntity wearer) {
         boolean leggings = !wearer.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
         OdmCurioRenderer.fit(leftLeg, leggings ? 1.08F : 1, leggings ? 1.30F : 1);
         OdmCurioRenderer.fit(rightLeg, leggings ? 1.08F : 1, leggings ? 1.30F : 1);
      }
   }
}
