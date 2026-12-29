package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.ODMCombatMode;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class ODMCombatMouseMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void shenron$odmCursor(double movementTime, CallbackInfo ci) {
        if (!ODMCombatMode.cursorCaptured()) return;
        ODMCombatMode.moveCursor(accumulatedDX, accumulatedDY);
        accumulatedDX = accumulatedDY = 0;
        ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void shenron$odmZoom(long window, double x, double y, CallbackInfo ci) {
        if (ODMCombatMode.scroll(window, y)) ci.cancel();
    }
}
