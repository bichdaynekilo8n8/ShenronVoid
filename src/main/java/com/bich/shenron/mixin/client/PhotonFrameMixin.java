package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.PhotonRenderPolicy;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.lowdragmc.photon.client.gameobject.FXObject", remap = false)
abstract class PhotonFrameMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void shenron$singleUpdate(VertexConsumer target, Camera camera, float partial, CallbackInfo ci) {
        if (PhotonRenderPolicy.bypassUpdate((FXObject) (Object) this, target, camera, partial)) ci.cancel();
    }
}
