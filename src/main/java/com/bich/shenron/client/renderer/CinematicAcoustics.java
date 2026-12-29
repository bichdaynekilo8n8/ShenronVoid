package com.bich.shenron.client.renderer;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.client.event.sound.SoundEvent.SoundSourceEvent;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.EXTEfx.*;

/** OpenAL effects on cinematic channels only. All game state is sampled by the voice on the client tick. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class CinematicAcoustics {
    public interface Source {
        float muffling();
        float reverb();
    }

    public interface ChannelHook {
        void shenron$acoustics(Source sound);
    }

    // NeoForge posts these concrete events on the channel executor.
    @SubscribeEvent
    public static void play(PlaySoundSourceEvent event) { bind(event); }

    @SubscribeEvent
    public static void stream(PlayStreamingSourceEvent event) { bind(event); }

    private static void bind(SoundSourceEvent event) {
        if (event.getSound() instanceof Source voice && event.getChannel() instanceof ChannelHook hook
                && !ModList.get().isLoaded("sound_physics_remastered")) hook.shenron$acoustics(voice);
    }

    private static Room shared;
    private static boolean warned;
    private final Source voice;
    private final int source;
    private final long context;
    private Room room;
    private int direct, send;
    private float lastDry = -1, lastWet = -1;
    private boolean closed;

    private CinematicAcoustics(Source voice, int source, long context) {
        this.voice = voice;
        this.source = source;
        this.context = context;
    }

    public static CinematicAcoustics attach(Source voice, int source) {
        CinematicAcoustics fx = null;
        try {
            long context = ALC10.alcGetCurrentContext();
            if (context == 0 || !AL.getCapabilities().ALC_EXT_EFX || !alIsSource(source)) return null;
            fx = new CinematicAcoustics(voice, source, context);
            fx.direct = alGenFilters();
            alFilteri(fx.direct, AL_FILTER_TYPE, AL_FILTER_LOWPASS);
            if (alGetError() != AL_NO_ERROR) throw new IllegalStateException("Low-pass filter unavailable");
            fx.room = Room.acquire(context);
            if (fx.room != null) {
                fx.send = alGenFilters();
                alFilteri(fx.send, AL_FILTER_TYPE, AL_FILTER_LOWPASS);
            }
            fx.update();
            return fx.closed ? null : fx;
        } catch (RuntimeException | LinkageError ex) {
            if (fx != null) fx.close();
            fallback(ex);
            return null;
        }
    }

    public void update() {
        if (closed) return;
        float dry = Math.clamp(voice.muffling(), 0F, 1F);
        float wet = Math.clamp(voice.reverb(), 0F, 1F);
        if (Math.abs(lastDry - dry) + Math.abs(lastWet - wet) < .012F) return;
        try {
            if (context != ALC10.alcGetCurrentContext()) return;
            // EFX copies filter state at assignment. Rebind only when the mix changes.
            alFilterf(direct, AL_LOWPASS_GAINHF, (float)Math.exp(-3.8 * dry));
            alSourcei(source, AL_DIRECT_FILTER, direct);
            if (room != null) {
                alFilterf(send, AL_LOWPASS_GAIN, wet * .62F);
                alFilterf(send, AL_LOWPASS_GAINHF, .82F - dry * .68F);
                AL11.alSource3i(source, AL_AUXILIARY_SEND_FILTER, room.slot, room.bus, send);
            }
            if (alGetError() != AL_NO_ERROR) throw new IllegalStateException("Channel filter binding failed");
            lastDry = dry;
            lastWet = wet;
        } catch (RuntimeException | LinkageError ex) {
            close();
            fallback(ex);
        }
    }

    public void close() {
        if (closed) return;
        closed = true;
        try {
            if (context != ALC10.alcGetCurrentContext()) return;
            if (alIsSource(source)) {
                if (direct != 0) alSourcei(source, AL_DIRECT_FILTER, AL_FILTER_NULL);
                if (room != null) AL11.alSource3i(source, AL_AUXILIARY_SEND_FILTER, AL_EFFECTSLOT_NULL, room.bus, AL_FILTER_NULL);
            }
            if (direct != 0) alDeleteFilters(direct);
            if (send != 0) alDeleteFilters(send);
        } catch (RuntimeException | LinkageError ex) {
            fallback(ex);
        } finally {
            if (room != null) room.release();
        }
    }

    private static void fallback(Throwable failure) {
        if (!warned) {
            warned = true;
            LogUtils.getLogger().debug("Cinematic sound using gain and pitch fallback", failure);
        }
    }

    // One reverb per device context, with an independent wet send for each voice.
    private static final class Room {
        final long context;
        final int slot, bus;
        int users;

        private Room(long context, int slot, int bus) {
            this.context = context;
            this.slot = slot;
            this.bus = bus;
        }

        static synchronized Room acquire(long context) {
            if (shared == null || shared.context != context) {
                long device = ALC10.alcGetContextsDevice(context);
                int sends = ALC10.alcGetInteger(device, ALC_MAX_AUXILIARY_SENDS);
                if (sends < 1) return null;
                int preset = alGenEffects();
                int slot = 0;
                try {
                    alEffecti(preset, AL_EFFECT_TYPE, AL_EFFECT_REVERB);
                    alEffectf(preset, AL_REVERB_DECAY_TIME, 1.74F);
                    alEffectf(preset, AL_REVERB_GAIN, .38F);
                    alEffectf(preset, AL_REVERB_GAINHF, .65F);
                    slot = alGenAuxiliaryEffectSlots();
                    alAuxiliaryEffectSloti(slot, AL_EFFECTSLOT_EFFECT, preset);
                    if (alGetError() != AL_NO_ERROR) return null;
                    shared = new Room(context, slot, sends - 1);
                    slot = 0;
                } finally {
                    if (preset != 0) alDeleteEffects(preset);
                    if (slot != 0) alDeleteAuxiliaryEffectSlots(slot);
                }
            }
            shared.users++;
            return shared;
        }

        void release() {
            synchronized (Room.class) {
                if (--users != 0) return;
                if (shared == this) shared = null;
                if (context == ALC10.alcGetCurrentContext()) alDeleteAuxiliaryEffectSlots(slot);
            }
        }
    }
}
