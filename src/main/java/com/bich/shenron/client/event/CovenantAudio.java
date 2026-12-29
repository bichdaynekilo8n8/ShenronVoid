package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.CovenantTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.UUID;

/** Optional non-looping soundtrack, driven by the same server clock as the scene. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CovenantAudio {
    private static final Vec3 CORE = AltarEncounter.anchor();
    private static UUID attempted;
    private static Track track;

    private CovenantAudio() { }

    static boolean quiet(ClientLevel level, Vec3 listener) {
        var scene = CovenantPacket.scene(level);
        return scene != null && level.getGameTime() - scene.start() >= CovenantTimeline.SILENCE
                && listener.distanceToSqr(CORE) <= 72 * 72;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        var scene = level == null ? null : CovenantPacket.scene(level);
        if (scene == null || player == null || player.distanceToSqr(CORE) > 96 * 96) {
            stop(mc);
            attempted = null;
            return;
        }
        long age = level.getGameTime() - scene.start();
        if (track != null && (track.level != level || !track.scene.equals(scene.id()) || age >= CovenantTimeline.SILENCE))
            stop(mc);
        if (quiet(level, player.position())) mc.getMusicManager().stopPlaying();
        if (mc.isPaused() || age < CovenantTimeline.MUSIC || age > CovenantTimeline.MUSIC + 2 || scene.id().equals(attempted))
            return;
        attempted = scene.id();
        var sound = ModSounds.SUMMONING_MUSIC.get();
        var available = mc.getSoundManager().getSoundEvent(sound.getLocation());
        if (available == null || available.getWeight() == 0) return;
        track = new Track(level, scene.id());
        mc.getMusicManager().stopPlaying();
        mc.getSoundManager().play(track);
    }

    private static void stop(Minecraft mc) {
        if (track != null) mc.getSoundManager().stop(track);
        track = null;
    }

    private static final class Track extends AbstractTickableSoundInstance {
        private final ClientLevel level;
        private final UUID scene;

        Track(ClientLevel level, UUID scene) {
            super(ModSounds.SUMMONING_MUSIC.get(), SoundSource.RECORDS, RandomSource.create());
            this.level = level;
            this.scene = scene;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = .72F;
        }

        @Override public void tick() {
            var mc = Minecraft.getInstance();
            var state = CovenantPacket.scene(level);
            if (mc.level != level || state == null || !scene.equals(state.id())
                    || level.getGameTime() - state.start() >= CovenantTimeline.SILENCE) {
                stop();
                return;
            }
            long age = level.getGameTime() - state.start();
            volume = .72F * (float) CovenantTimeline.envelope(age, CovenantTimeline.MUSIC - 1,
                    CovenantTimeline.MUSIC + 9, CovenantTimeline.RESTORE, CovenantTimeline.SILENCE);
        }
    }
}
