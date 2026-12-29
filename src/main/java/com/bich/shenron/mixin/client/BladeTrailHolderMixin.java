package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.BladeTrailClient;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class BladeTrailHolderMixin {
   @Inject(method = "renderArmWithItem", at = @At("HEAD"))
   private void bichsan$trailHolderBegin(
      LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffers, int packedLight, CallbackInfo ci
   ) {
      BladeTrailClient.beginHeldItem(entity);
   }

   @Inject(method = "renderArmWithItem", at = @At("RETURN"))
   private void bichsan$trailHolderEnd(
      LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffers, int packedLight, CallbackInfo ci
   ) {
      BladeTrailClient.endHeldItem();
   }
}
