package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class GuardianFlightMixin {
    @Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
    private void shenron$grounded(CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player)(Object)this;
        if (GuardianAppearance.marked(player) && player.getCooldowns().isOnCooldown(player.getItemBySlot(EquipmentSlot.CHEST).getItem()))
            cir.setReturnValue(false);
    }
}
