package com.bich.shenron.mixin.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class ODMCrouchMixin {
   @Inject(method = "setPose", at = @At("HEAD"), cancellable = true)
   private void preventAirborneCrouchPoseSet(Pose pose, CallbackInfo ci) {
      if (pose == Pose.CROUCHING && (Object) this instanceof LocalPlayer player && bichsan$shouldBlockCrouch(player)) {
         ci.cancel();
      }
   }

   @Inject(method = "getPose", at = @At("RETURN"), cancellable = true)
   private void overrideCrouchPoseGet(CallbackInfoReturnable<Pose> cir) {
      if (cir.getReturnValue() == Pose.CROUCHING && (Object) this instanceof LocalPlayer player && bichsan$shouldBlockCrouch(player)) {
         cir.setReturnValue(Pose.STANDING);
      }
   }

   private static boolean bichsan$shouldBlockCrouch(LocalPlayer player) {
      return !player.onGround() && com.bich.shenron.odm.ODMNetworking.controlsLocalTravel(player);
   }
}
