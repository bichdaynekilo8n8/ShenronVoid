package com.bich.shenron.mixin;

import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ServerPlayer#doTick is invoked by its connection, outside ServerLevel's entity loop. */
@Mixin(ServerPlayer.class)
public abstract class TemporalPlayerMixin {
    @Inject(method = "doTick", at = @At("HEAD"), cancellable = true)
    private void shenron$playerClock(CallbackInfo ci) {
        ServerPlayer player=(ServerPlayer)(Object)this;
        if (TemporalDominion.skip(player)) {
            com.bich.shenron.temporal.TemporalEntityTime.skipped(player);
            ci.cancel();
        }
    }
}
