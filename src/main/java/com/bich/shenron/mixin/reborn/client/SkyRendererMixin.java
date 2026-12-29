package com.bich.shenron.mixin.reborn.client;

import com.bich.shenron.reborn.client.NebulaSky;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class SkyRendererMixin {
    @Inject(method = "renderEndSky", at = @At("HEAD"), cancellable = true)
    private void reborn$nebula(PoseStack pose, CallbackInfo ci) {
        if (NebulaSky.render(pose)) ci.cancel();
    }
}
