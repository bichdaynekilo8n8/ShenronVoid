package com.bich.shenron.mixin.client;

import com.bich.shenron.client.event.ShenronBossMusicHandler;
import com.bich.shenron.client.renderer.GuardianAtmosphere;
import com.bich.shenron.client.renderer.GatewayAudioController;
import com.bich.shenron.client.renderer.VictoryClient;
import com.bich.shenron.reborn.client.BossMusic;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.google.common.collect.Multimap;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;

@Mixin(SoundEngine.class)
abstract class GuardianSoundMixin {
    @Shadow @Final private Multimap<SoundSource, SoundInstance> instanceBySource;
    @Shadow @Final private List<TickableSoundInstance> tickingSounds;
    @Shadow @Final private Map<SoundInstance, Integer> soundDeleteTime;

    // 1.21.1 removes muted channels before its normal stopped-channel cleanup runs.
    @Inject(method = "tickNonPaused", at = @At(value = "INVOKE", target = "Ljava/util/Iterator;remove()V", ordinal = 0))
    private void shenron$releaseMutedTrack(CallbackInfo ci, @Local SoundInstance sound) {
        if (!(sound instanceof com.bich.shenron.client.renderer.CinematicAcoustics.Source)
                && !(sound.getSource() == SoundSource.RECORDS
                && (BossMusic.isGuardianMusic(sound) || ShenronBossMusicHandler.isBossTrack(sound)))) return;
        soundDeleteTime.remove(sound);
        instanceBySource.remove(sound.getSource(), sound);
        tickingSounds.remove(sound);
    }

    // Keep cinematic fades on the guardian soundtrack without ducking ordinary jukeboxes.
    @ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
    private float shenron$guardianMix(float gain, SoundInstance sound) {
        if (!BossMusic.isGuardianMusic(sound)) return gain;
        float records = VictoryClient.volume(SoundSource.RECORDS);
        float environment = VictoryClient.volume(SoundSource.AMBIENT);
        if (records != environment && records > 0) gain *= environment / records;
        return gain * GuardianAtmosphere.attenuation();
    }

    @Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN"), cancellable = true)
    private void shenron$duck(float volume, SoundSource source, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValueF() * VictoryClient.volume(source));
        if ((source == SoundSource.MUSIC || source == SoundSource.WEATHER || source == SoundSource.NEUTRAL)
                && GuardianAtmosphere.attenuation() < 1)
            cir.setReturnValue(cir.getReturnValueF() * GuardianAtmosphere.attenuation());
        if (source == SoundSource.WEATHER || source == SoundSource.MUSIC || source == SoundSource.NEUTRAL)
            cir.setReturnValue(cir.getReturnValueF() * GatewayAudioController.environmentVolume());
    }
}
