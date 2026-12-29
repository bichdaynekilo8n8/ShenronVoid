package com.bich.shenron.mixin;

import com.bich.shenron.odm.OdmItems;
import com.bich.shenron.odm.OdmHarness;
import com.bich.shenron.odm.ServerHookTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class ODMHurtVelocityMixin {
   private Vec3 shenron$odm$savedVelocity = null;

   @Inject(method = "hurt", at = @At("HEAD"))
   private void saveVelocityBeforeHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
      LivingEntity entity = (LivingEntity)(Object)this;
      if (entity instanceof Player player
         && OdmItems.isODMGear(OdmHarness.getGear(player).getItem())
         && ServerHookTracker.hasActiveHook(player.getUUID())) {
         this.shenron$odm$savedVelocity = player.getDeltaMovement();
      }
   }

   @Inject(method = "hurt", at = @At("RETURN"))
   private void restoreVelocityAfterHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
      LivingEntity entity = (LivingEntity)(Object)this;
      if (entity instanceof Player player && this.shenron$odm$savedVelocity != null) {
         player.setDeltaMovement(this.shenron$odm$savedVelocity);
         player.hurtMarked = true;
         this.shenron$odm$savedVelocity = null;
      }
   }
}
