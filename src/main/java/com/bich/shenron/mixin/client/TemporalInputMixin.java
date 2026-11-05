package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep player actions on the same clock as movement/item use, without queuing stale input. */
@Mixin(Minecraft.class)
public abstract class TemporalInputMixin {
    private static boolean shenron$frozen() {
        var player = Minecraft.getInstance().player;
        return player != null && TemporalDominion.skip(player);
    }
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void shenron$attack(CallbackInfoReturnable<Boolean> cir) {
        if (shenron$frozen()) cir.setReturnValue(false);
    }
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void shenron$breaking(boolean held, CallbackInfo ci) { if (shenron$frozen()) ci.cancel(); }
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void shenron$use(CallbackInfo ci) { if (shenron$frozen()) ci.cancel(); }
}
