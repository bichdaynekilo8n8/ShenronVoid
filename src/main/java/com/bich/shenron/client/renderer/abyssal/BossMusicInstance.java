package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.reborn.effects.BossMusicPlan;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class BossMusicInstance extends AbstractTickableSoundInstance {
    private final LivingEntity boss;
    private final boolean abyssal;
    private final int skipMillis;
    private int playedTicks;
    private boolean retiring;

    public BossMusicInstance(LivingEntity boss, SoundEvent sound, BossMusicPlan theme, int resumeTicks) {
        super(sound, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.boss = boss;
        this.abyssal = theme == BossMusicPlan.ABYSSAL;
        this.skipMillis = theme.leadInMillis + Math.min(resumeTicks, 600) * 50;
        looping = true;
        relative = true;
        attenuation = Attenuation.NONE;
        volume = abyssal ? (resumeTicks > 0 ? .75f : .24f) : 1f;
    }

    public void fadeOut(boolean fade) { retiring = fade; }
    public int playedTicks() { return playedTicks; }

    @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean loop) {
        var stream = buffers.getStream(sound.getPath(), loop);
        // Skip the already heard opening off the render thread. Bound decoding even on a stalled transfer.
        return stream.thenApplyAsync(audio -> {
            var format = audio.getFormat();
            int bytes = Math.round(skipMillis * format.getFrameRate() / 1000) * format.getFrameSize();
            try {
                while (bytes > 0) {
                    int read = audio.read(Math.min(bytes, 65536)).remaining();
                    if (read == 0) break;
                    bytes -= read;
                }
                return audio;
            } catch (IOException error) {
                try { audio.close(); } catch (IOException close) { error.addSuppressed(close); }
                throw new CompletionException(error);
            }
        }, Util.backgroundExecutor());
    }

    @Override public void tick() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level != boss.level() || boss.isRemoved()) {
            stop();
            return;
        }
        playedTicks++;
        if (!abyssal) {
            if (boss.isDeadOrDying()) stop();
        } else if (retiring || boss.isDeadOrDying() || boss.distanceToSqr(mc.player) >= 4096) {
            volume = Math.max(0, volume - .015f);
            if (volume == 0) stop();
        } else {
            volume = Math.min(.75f, volume + .11f);
        }
    }
}
