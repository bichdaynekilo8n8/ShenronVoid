package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class TemporalParticlesMixin {
    private static boolean shenron$slowed(Particle particle) {
        var level = Minecraft.getInstance().level;
        if (level == null) return false;
        var point = (TemporalParticleAccessor) particle;
        return TemporalDominion.contains(level, point.shenron$x(), point.shenron$y(), point.shenron$z());
    }
    @Inject(method = "tickParticle", at = @At("HEAD"), cancellable = true)
    private void shenron$particleClock(Particle particle, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        if(level!=null){
            var point=(TemporalParticleAccessor)particle;
            if(TemporalDominion.skipAt(level,point.shenron$x(),point.shenron$y(),point.shenron$z()))ci.cancel();
        }
    }
    // NeoForge 1.21.1 moves the particle loop into this five-argument overload.
    // The vanilla three-argument render method only delegates to it. Select the
    // exact descriptor so Mixin does not stop at that delegating overload.
    // This NeoForge-added signature has no vanilla obfuscation mapping; NeoForge
    // 1.21.1 uses Mojang names at runtime, including Particle.render below.
    @Redirect(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                    remap = false),
            remap = false, require = 1, expect = 1)
    private void shenron$particleFrame(Particle particle, VertexConsumer out, Camera camera, float partial) {
        var level = Minecraft.getInstance().level;
        if (level != null && shenron$slowed(particle))
            {
                var point=(TemporalParticleAccessor)particle;
                partial=TemporalDominion.partialAt(level,point.shenron$x(),point.shenron$y(),point.shenron$z(),partial);
            }
        particle.render(out, camera, partial);
    }
}
