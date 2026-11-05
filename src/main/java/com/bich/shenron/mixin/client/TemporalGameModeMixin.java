package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class TemporalGameModeMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void shenron$delay(CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player != null && TemporalDominion.skip(player)) ci.cancel();
    }
}
