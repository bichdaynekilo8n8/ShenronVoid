package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.ODMReleaseSpinHandler;
import com.bich.shenron.odm.ODMTorpedoTilt;
import com.bich.shenron.odm.ODMUpOrbitTilt;
import com.bich.shenron.odm.TorpedoHitbox;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class ODMReleaseSpinMixin {
   @Inject(method = "setupRotations", at = @At("HEAD"))
   private void bichsan$releaseSpin(LivingEntity entity, PoseStack poseStack, float bob, float bodyYaw, float partialTick, float scale, CallbackInfo ci) {
      if (entity instanceof AbstractClientPlayer player) {
         Quaternionf rot = ODMReleaseSpinHandler.getRenderRotation(player.getUUID(), partialTick, new Quaternionf());
         Quaternionf tilt = ODMUpOrbitTilt.getRenderRotation(player.getUUID(), partialTick);
         if (tilt != null) {
            rot = rot == null ? tilt : tilt.mul(rot);
         }

         Quaternionf torpedo = ODMTorpedoTilt.getRenderRotation(player.getUUID(), partialTick, bodyYaw);
         if (torpedo != null) {
            rot = rot == null ? torpedo : torpedo.mul(rot);
         }

         if (rot != null) {
            float height = TorpedoHitbox.isSmall(player) ? 1.8F : entity.getBbHeight();
            float pivot = height * 0.5F / scale;
            poseStack.translate(0.0F, pivot, 0.0F);
            poseStack.mulPose(rot);
            poseStack.translate(0.0F, -pivot, 0.0F);
         }
      }
   }
}
