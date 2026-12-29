package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.CinematicAcoustics;
import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
abstract class CinematicChannelMixin implements CinematicAcoustics.ChannelHook {
    @Shadow @Final private int source;
    @Unique private CinematicAcoustics shenron$effects;

    @Override public void shenron$acoustics(CinematicAcoustics.Source sound) {
        if (shenron$effects == null) shenron$effects = CinematicAcoustics.attach(sound, source);
    }

    @Inject(method = "setVolume", at = @At("TAIL"))
    private void shenron$mix(float volume, CallbackInfo ci) {
        if (shenron$effects != null) shenron$effects.update();
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void shenron$release(CallbackInfo ci) {
        if (shenron$effects != null) {
            shenron$effects.close();
            shenron$effects = null;
        }
    }
}
