package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.DomainTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;


import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import com.bich.shenron.world.fracture.DomainSignal;
import com.bich.shenron.world.fracture.DomainTimeline.State;
import com.bich.shenron.client.renderer.SpatialSoundController.Bus;
import com.bich.shenron.client.renderer.SpatialSoundController.Priority;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DomainAudio {
    private static UUID domain;
    private static long voice, previousSignal = Long.MIN_VALUE;
    private static double age = -1;
    private static State state;
    private static int phase;
    private static boolean signalHeard;

    private DomainAudio() {}

    static void tick(DomainClient.View view, long now, boolean relic) {
        if (CovenantClientConfig.REALITY_VOLUME.get() <= 0) { clear(); return; }
        var field = view.field();
        var at = field.center();
        boolean continuing = field.id().equals(domain);
        if (!continuing) {
            clear();
            domain = field.id();
            voice = domain.getMostSignificantBits() ^ domain.getLeastSignificantBits() ^ field.opened();
        }
        double gain = view.intensity() * view.fade() * CovenantClientConfig.REALITY_VOLUME.get();
        SpatialSoundController.loop(voice, "shenronvoid:domain_" + field.key(), at.add(0, 2, 0),
                .48 * gain * (.65 + .35 * view.reveal()), .92 + .04 * field.phase(), Math.clamp(field.radius() + 24, 64, 160),
                Bus.ENVIRONMENT, Priority.AMBIENCE);
        if (relic) RelicAudioController.resonate(view.kind());
        if (continuing && field.state() == State.FORMING) {
            if (crossed(age, view.age(), field.at(5))) one("shenronvoid:sovereign_charge", at, .47 * gain, .76, Priority.INTERACTION);
            if (view.kind() != RelicEnergy.DESTRUCTION && crossed(age, view.age(), field.releaseTick()))
                one(view.kind() == RelicEnergy.ABYSSAL ? "shenronvoid:sovereign_heartbeat" : "shenronvoid:sovereign_fracture",
                        at, .86 * gain, .82, Priority.IMPACT);
            int stable = field.at(switch (view.kind()) {
                case ABYSSAL -> 180;
                case DESTRUCTION -> 200;
                case ETERNITY -> 260;
            });
            if (crossed(age, view.age(), stable)) one("shenronvoid:sovereign_release", at, .51 * gain, 1, Priority.INTERACTION);
        }
        if (continuing && field.live() && field.phase() != phase)
            one("shenronvoid:sovereign_fracture", at, .51 * gain, .68 + .10 * field.phase(), Priority.INTERACTION);
        if (continuing && field.state() == State.COLLAPSING && state != State.COLLAPSING
                && now - field.since() <= 3 && DomainClient.absorption() == null)
            one("shenronvoid:sovereign_fracture", at, .52 * gain, .69, Priority.IMPACT);

        var player = Minecraft.getInstance().player;
        var signal = field.signal(player);
        if (signal != null && field.state() == State.ACTIVE) {
            if (previousSignal != signal.start()) {
                previousSignal = signal.start();
                signalHeard = false;
            }
            long release = signal.start() + signal.delay();
            if (continuing && !signalHeard && now >= release && now - release <= 3
                    && (signal.kind() != DomainSignal.Kind.RESURRECTION || signal.resolved())) {
                signalHeard = true;
                String cue = switch (signal.kind()) {
                    case HEARTBEAT -> "shenronvoid:sovereign_heartbeat";
                    case HUNT -> "shenronvoid:fracture_whisper";
                    case ROOTS, RESURRECTION -> "relic.abyssal.soul";
                    case THRONE, DESTRUCTION, PILLARS -> "relic.destruction.explosion";
                    case CORRUPTION -> "relic.destruction.ash";
                    case STORM -> "shenronvoid:fracture_thunder";
                    case GRAVITY, PULL -> "relic.eternity.slow";
                    case RIFT, COLLAPSE -> "shenronvoid:sovereign_fracture";
                };
                one(cue, signal.origin(), .78 * gain, 1.04 - .10 * signal.phase(), Priority.IMPACT);
            }
        }
        age = view.age();
        state = field.state();
        phase = field.phase();
    }

    private static boolean crossed(double previous, double current, int tick) {
        return previous < tick && current >= tick && current - tick <= 3;
    }

    private static void one(String id, Vec3 at, double gain, double pitch, Priority priority) {
        SpatialSoundController.one(voice, id, at, gain, pitch, 128, Bus.RITUAL, priority, 2);
    }

    static void clear() {
        if (domain != null) SpatialSoundController.cancel(voice);
        domain = null;
        previousSignal = Long.MIN_VALUE;
        signalHeard = false;
        age = -1;
    }

    // Avoid changing sliders or replacing other mods' tickable, positional or looping sounds.
    @SubscribeEvent public static void muffle(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || sound instanceof TickableSoundInstance || sound.isLooping()
                || !sound.getLocation().getNamespace().equals("minecraft")
                || sound.getSource() != SoundSource.AMBIENT && sound.getSource() != SoundSource.WEATHER) return;
        var v = DomainClient.view(0);
        if (v == null || !DomainClient.visuals() || !v.field().live() || !v.kind().closed()) return;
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
