package com.bich.shenron.odm;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

final class FadingLoopSound extends AbstractTickableSoundInstance {
    private final Entity entity;
    private final float fadeIn, fadeOut;
    private float targetPitch, targetVolume;
    private boolean fading;

    FadingLoopSound(SoundEvent event, SoundSource source, float volume, float pitch,
                    double x, double y, double z, float fadeIn, float fadeOut) {
        this(event, source, volume, pitch, null, fadeIn, fadeOut, 0);
        relative = true;
        attenuation = Attenuation.NONE;
        this.x = x; this.y = y; this.z = z;
    }

    FadingLoopSound(SoundEvent event, SoundSource source, float volume, float pitch,
                    Entity entity, float fadeIn, float fadeOut, double range) {
        super(event, source, RandomSource.create());
        this.entity = entity;
        this.targetVolume = volume;
        this.pitch = this.targetPitch = pitch;
        this.fadeIn = fadeIn;
        this.fadeOut = fadeOut;
        this.volume = 0.01F;
        looping = true;
        updatePosition();
    }

    void fadeOut() { fading = true; }
    void cancelFadeOut() { fading = false; }
    boolean isStopping() { return fading; }
    void setTargetPitch(float pitch) { targetPitch = pitch; }
    void setTargetVolume(float volume) { targetVolume = volume; }

    private void updatePosition() {
        if (entity == null) return;
        x = entity.getX(); y = entity.getY(); z = entity.getZ();
    }

    @Override public void tick() {
        if (entity != null && entity.isRemoved()) stop();
        updatePosition();
        pitch += (targetPitch - pitch) * 0.25F;
        float difference = (fading ? 0 : targetVolume) - volume;
        volume += Math.clamp(difference, -fadeOut, fadeIn);
        if (fading && volume <= 0) stop();
    }
}
