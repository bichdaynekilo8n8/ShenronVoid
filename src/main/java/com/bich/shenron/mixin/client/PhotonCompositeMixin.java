package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.PhotonRenderPolicy;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.photon.client.compat.iris.IrisFrameTarget;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;
import java.util.Queue;

/** Select a target for this batch only. No global Iris or Photon config override. */
@Pseudo
@Mixin(targets = "com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline", remap = false)
abstract class PhotonCompositeMixin {
    @Shadow @Final private Map<PhotonFXRenderPass, Queue<IParticle>> particles;

    @ModifyExpressionValue(method = "build", at = @At(value = "INVOKE",
            target = "Lcom/lowdragmc/photon/client/compat/iris/IrisCompat;resolveFrameTarget(Z)Lcom/lowdragmc/photon/client/compat/iris/IrisFrameTarget;"),
            require = 1)
    private IrisFrameTarget shenron$target(IrisFrameTarget target) {
        return target == null ? null : PhotonRenderPolicy.target(target, particles.values());
    }
}
