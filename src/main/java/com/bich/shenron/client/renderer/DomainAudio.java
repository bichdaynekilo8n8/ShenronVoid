package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.DomainTimeline;
import com.bich.shenron.world.fracture.abyssal.WRSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DomainAudio {
    private static final List<Voice> VOICES = new ArrayList<>();
    private static Voice atmosphere;

    private DomainAudio() {}

    private static final class Voice extends AbstractTickableSoundInstance {
        final float gain;
        Voice(SoundEvent event, float gain, float pitch, boolean repeat) {
            super(event, SoundSource.AMBIENT, RandomSource.create());
            this.gain = gain;
            this.pitch = pitch;
            relative = true;
            attenuation = Attenuation.NONE;
            looping = repeat;
            tick();
        }
        @Override public boolean canStartSilent() { return true; }
        @Override public void tick() {
            var v = DomainClient.view(0);
            if (v == null) { stop(); return; }
            double mix = v.intensity();
            if (looping) {
                mix *= v.power() * (.48 + .41 * v.reveal() + .11 * v.pulse()) * v.fade();
                pitch = .94f + .03f * v.field().phase();
            } else mix = Math.max(.35, mix);
            volume = (float)(gain * mix * CovenantClientConfig.REALITY_VOLUME.get());
        }
    }

    private static Voice play(SoundEvent sound, float gain, float pitch, boolean repeat) {
        var voice = new Voice(sound, gain, pitch, repeat);
        VOICES.add(voice);
        Minecraft.getInstance().getSoundManager().play(voice);
        return voice;
    }

    private static boolean crossed(long last, long now, long beat) {
        return last < beat && now >= beat && now - beat < 3;
    }

    private static long lastBeat=-1;
    static void tick(DomainClient.View v, long last, long now, boolean relic) {
        var manager = Minecraft.getInstance().getSoundManager();
        if (CovenantClientConfig.REALITY_VOLUME.get() <= 0) { clear(); return; }
        VOICES.removeIf(s -> !manager.isActive(s));
        if (atmosphere == null || now % 40 == 0 && !manager.isActive(atmosphere)) {
            atmosphere = play(switch (v.kind()) {
                case ABYSSAL -> ModSounds.DOMAIN_ABYSSAL.get();
                case DESTRUCTION -> ModSounds.DOMAIN_DESTRUCTION.get();
                case ETERNITY -> ModSounds.DOMAIN_ETERNITY.get();
            }, .45f, 1, true);
        }
        if (relic) RelicAudioController.resonate(v.kind());
        var field = v.field();
        if (field.state() == DomainTimeline.State.FORMING) {
            if(field.energy().closed()) {
                now=field.opened()+(long)v.age();
                last=lastBeat<0 ? now : lastBeat;
                lastBeat=Math.max(last,now);
            }
            if (crossed(last, now, field.opened() + 5)) play(switch (v.kind()) {
                case ABYSSAL -> WRSounds.BOSS_HEARTBEAT.get();
                case DESTRUCTION -> ModSounds.SOVEREIGN_CHARGE.get();
                case ETERNITY -> ModSounds.cinematic("relic.eternity.echo");
            }, .65f, .76f, false);
            if (crossed(last, now, field.opened() + field.releaseTick())) play(switch (v.kind()) {
                case ABYSSAL -> WRSounds.BOSS_SLAM.get();
                case DESTRUCTION -> ModSounds.cinematic("relic.destruction.explosion");
                case ETERNITY -> ModSounds.SOVEREIGN_FRACTURE.get();
            }, .85f, .79f, false);
            if (crossed(last, now, field.opened() + field.at(switch (v.kind()) {
                case ABYSSAL -> 180; case DESTRUCTION -> 200; case ETERNITY -> 260;
            })))
                play(ModSounds.SOVEREIGN_RELEASE.get(), .49f, .75f + .13f * v.kind().ordinal(), false);
        }
        // Extraction owns the collapse cues while the domain bed fades underneath it.
        if (v.ending() && DomainClient.absorption() == null && crossed(last, now, field.since() + 10))
            play(v.kind() == RelicEnergy.ABYSSAL ? ModSounds.cinematic("relic.abyssal.soul") :
                    ModSounds.SOVEREIGN_FRACTURE.get(), .42f, .72f + .12f * v.kind().ordinal(), false);
    }

    static void phase(int phase) {
        if (CovenantClientConfig.REALITY_VOLUME.get() > 0)
            play(ModSounds.SOVEREIGN_FRACTURE.get(), .42f, .63f + .13f * phase, false);
    }

    static void clear() {
        lastBeat=-1;
        var manager = Minecraft.getInstance().getSoundManager();
        for (var voice : VOICES) manager.stop(voice);
        VOICES.clear();
        atmosphere = null;
    }

    // Avoid changing sliders or replacing other mods' tickable, positional or looping sounds.
    @SubscribeEvent public static void muffle(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof TickableSoundInstance || sound.isLooping()
                || !sound.getLocation().getNamespace().equals("minecraft")
                || sound.getSource() != SoundSource.AMBIENT && sound.getSource() != SoundSource.WEATHER) return;
        var v = DomainClient.view(0);
        if (v == null || !v.field().live() || !v.kind().closed()) return;
        double attenuation=v.field().state()==DomainTimeline.State.FORMING
                ? .92*com.bich.shenron.world.fracture.FractureTimeline.smooth(v.age()/v.field().expansionTicks(),0,.85)
                : v.kind()==RelicEnergy.ABYSSAL ? 1 : 0;
        float gain = (float)(1-v.intensity()*attenuation);
        SoundInstance original = sound;
        event.setSound(new AbstractSoundInstance(sound.getLocation(), sound.getSource(), RandomSource.create()) {
            {
                x = original.getX(); y = original.getY(); z = original.getZ();
                attenuation = original.getAttenuation();
                relative = original.isRelative();
                delay = original.getDelay();
            }
            @Override public WeighedSoundEvents resolve(SoundManager manager) {
                var resolved = original.resolve(manager);
                this.sound = original.getSound();
                return resolved;
            }
            @Override public float getVolume() { return original.getVolume() * gain; }
            @Override public float getPitch() { return original.getPitch() * .97f; }
            @Override public boolean canPlaySound() { return original.canPlaySound(); }
        });
    }
}
