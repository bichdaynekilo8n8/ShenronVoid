package com.bich.shenron.mixin.client;

import com.bich.shenron.world.fracture.GuardianAppearance;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Warden.class)
abstract class GuardianWardenEventsMixin {
    // The awakened heartbeat is a positional sound on the server's phase clock.
    @Inject(method = "getHeartBeatDelay", at = @At("HEAD"), cancellable = true)
    private void shenron$heartbeat(CallbackInfoReturnable<Integer> cir) {
        if (GuardianAppearance.started((Warden)(Object)this) >= 0) cir.setReturnValue(Integer.MAX_VALUE);
    }
}
