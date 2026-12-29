package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.SkyfractureSceneRenderer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Dim only the sky contribution, leaving block light, gamma and night vision to vanilla. */
@Mixin(LightTexture.class)
abstract class FractureLightMixin {
    @ModifyExpressionValue(method = "updateLightTexture", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getSkyDarken(F)F"))
    private float shenronvoid$eclipse(float daylight) {
        return SkyfractureSceneRenderer.eclipseLight(daylight);
    }
}
