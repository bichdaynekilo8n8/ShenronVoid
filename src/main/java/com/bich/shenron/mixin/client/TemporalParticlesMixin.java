package com.bich.shenron.mixin.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class TemporalParticlesMixin {
    @Unique private static boolean shenron$renderHookLogged;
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
    // 1.21.1 NeoForge delegates the vanilla three-argument render overload to
    // its five-argument overload. Match by name so either overload can host the
    // invocation; remap Particle.render, which is a vanilla method. A missing
    // invocation on another rendering backend must never crash game startup.
    @Redirect(method = "render",
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"),
            require = 0, expect = 1)
    private void shenron$particleFrame(Particle particle, VertexConsumer out, Camera camera, float partial) {
        if (!shenron$renderHookLogged) {
            shenron$renderHookLogged = true;
            ShenronMod.LOGGER.debug("[P0/Mixin] ParticleEngine render interpolation hook active");
        }
        var level = Minecraft.getInstance().level;
        if (level != null && shenron$slowed(particle))
            {
                var point=(TemporalParticleAccessor)particle;
                partial=TemporalDominion.partialAt(level,point.shenron$x(),point.shenron$y(),point.shenron$z(),partial);
            }
        particle.render(out, camera, partial);
    }
}
