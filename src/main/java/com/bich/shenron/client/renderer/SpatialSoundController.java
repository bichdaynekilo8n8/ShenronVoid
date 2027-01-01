package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import static com.bich.shenron.world.altar.CovenantClientConfig.*;

/** One mixer per local listener. All scheduling is on the client tick, including portal views. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class SpatialSoundController {
    enum Bus {
        COMBAT(AUDIO_COMBAT), RELIC(AUDIO_RELIC), RITUAL(AUDIO_RITUAL), PORTAL(AUDIO_PORTAL), THUNDER(AUDIO_THUNDER),
        ENVIRONMENT(AUDIO_ENVIRONMENT), REALM(AUDIO_REALM), WHISPERS(AUDIO_WHISPERS);
        final ModConfigSpec.DoubleValue gain;
        Bus(ModConfigSpec.DoubleValue gain) { this.gain = gain; }
    }
    enum Priority { DETAIL, AMBIENCE, MOVING, INTERACTION, IMPACT }

    private record Key(long owner, String id) {}
    private static final Map<Key, Long> cooldown = new HashMap<>();
    private static final Map<String, ResourceLocation> previousSample = new HashMap<>();
    private static final ArrayList<Voice> voices = new ArrayList<>(14);
    private static ClientLevel level;
    private static Vec3 listener = Vec3.ZERO;
    private static int budget, probes;
    private static long tick;
    private static double duck, room;
    private static float environment = 1;
    private static volatile boolean reloaded;
    private static boolean enabled;

    private SpatialSoundController() {}

    @SubscribeEvent public static void reload(SoundEngineLoadEvent event) { reloaded = true; }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (level != null) stop(mc);
            return;
        }
        boolean changed = level != mc.level;
        if (changed) {
            boolean crossing = level != null && GatewayAudioController.changingWorld(level, mc.level);
            if (!crossing) GatewayAudioController.clear();
            reset(mc, crossing);
            level = mc.level;
        }
        if (reloaded) {
            // The engine has dropped every channel. Retain cue cursors and cooldowns.
            reloaded = false;
            voices.clear();
            previousSample.clear();
        }
        ++tick;
        duck = 1;
        listener = mc.gameRenderer.getMainCamera().isInitialized() && !changed
                ? mc.gameRenderer.getMainCamera().getPosition() : mc.player.getEyePosition();
        budget = switch (GATEWAY_QUALITY.get()) {
            case LOW -> 6;
            case MEDIUM -> 8;
            case HIGH -> 10;
            case ULTRA -> 12;
        };
        probes = budget <= 8 ? 1 : 2;
        if (changed || tick % 12 == 0) {
            room = level.canSeeSky(BlockPos.containing(listener)) ? .08 : .63;
        }
        enabled = AUDIO_MASTER.get() > 0 && (mc.options.getSoundSourceVolume(SoundSource.AMBIENT) > 0
                || mc.options.getSoundSourceVolume(SoundSource.HOSTILE) > 0)
                && mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0;
        SoundManager manager = mc.getSoundManager();
        for (int i = voices.size() - 1; i >= 0; i--) {
            Voice v = voices.get(i);
            if (!enabled || v.isStopped() || v.started && !manager.isActive(v)) {
                if (v.started && !v.isStopped()) v.release(manager);
                voices.remove(i);
            }
        }
        while (voices.size() > budget) {
            var quietest = lowestPriority();
            quietest.release(manager);
            voices.remove(quietest);
        }
        if ((tick & 63) == 0) cooldown.values().removeIf(end -> tick >= end);
        GatewayAudioController.tick(mc, com.bich.shenron.world.fracture.UnknownGatewayPacket.client(level));
        RelicAudioController.tick(mc);
        VfxDirector.audio(level);
        LindverSkillVfx.audio();
        ShenronCombatVfx.audio(level);
        ShenronCinematicVfx.audio(level);
        HeavenlyPunishmentRenderer.audio(level);
        refreshEnvironment(mc);
        if (voices.isEmpty()) return;

        double total = 0;
        for (Voice voice : voices) {
            voice.mix(mc);
            total += voice.volumeNow;
        }
        double limiter = AUDIO_MASTER.get() * Math.min(1, AUDIO_PEAK.get() / Math.max(.001, total));
        for (Voice voice : voices) {
            voice.apply(manager, limiter);
        }
    }

    static void stop(Minecraft mc) {
        reset(mc, false);
        level = null;
        enabled = false;
        GatewayAudioController.clear();
    }

    private static void reset(Minecraft mc, boolean crossing) {
        for (int i = voices.size()-1; i >= 0; i--) {
            var voice = voices.get(i);
            if (crossing && voice.key.id.equals("unknown_realm.wind")) continue;
            voice.release(mc.getSoundManager());
            voices.remove(i);
        }
        previousSample.clear();
        cooldown.clear();
        RelicAudioController.reset();
        duck = 1;
        refreshEnvironment(mc);
    }

    static void duck(Bus bus, double gain) {
        if (enabled && bus.gain.get() > 0) duck = Math.min(duck, Math.clamp(gain, 0, 1));
    }
    static float environmentGain() { return environment; }

    private static void refreshEnvironment(Minecraft mc) {
        // Vanilla only recalculates volume for non-tickable sources on a category refresh.
        // A zero value stops existing channels instead of bringing them back after the hit.
        float next = (float)Math.max(.025, duck);
        if (environment == next || next != 1 && Math.abs(next-environment) < .025F) return;
        environment = next;
        mc.getSoundManager().updateSourceVolume(SoundSource.WEATHER, mc.options.getSoundSourceVolume(SoundSource.WEATHER));
    }

    static void effect(long owner, ResourceLocation sound, Vec3 position) {
        net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getOptional(sound).ifPresent(event ->
                one(owner, sound.toString(), position, 1, 1, 64, Bus.COMBAT, Priority.INTERACTION, 4));
    }

    private static net.minecraft.sounds.SoundEvent resolveEvent(String name) {
        return name.indexOf(':') < 0 ? ModSounds.cinematic(name)
                : net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(name));
    }

    static void channel(VfxDirector.Instance instance, VfxDefinition.Channel cue) {
        var frame = instance.frame;
        var mouth = instance.current.position();
        long id = instance.seed;
        double charge = Math.clamp(frame.age() / (double) Math.max(1, cue.timeline().release()), 0, 1);
        if (instance.ignition)
            one(id, cue.ignition(), mouth, .82, .78, 64, Bus.COMBAT, Priority.INTERACTION, 8);
        if (instance.fire)
            one(id, cue.fire(), frame.origin(), 1, .85, 80, Bus.COMBAT, Priority.IMPACT, 8);
        if (instance.impact)
            one(id, cue.impact(), frame.end(), .54, .93, 64, Bus.COMBAT, Priority.IMPACT, cue.timeline().interval() - 1);
        if (instance.phase != VfxTimeline.Phase.AFTERMATH)
            loop(id, cue.loop(), mouth, .18 + charge * .34, frame.firing() ? .92 : .62 + charge * .54,
                    64, Bus.COMBAT, Priority.MOVING);
    }

    static void cancel(long owner) {
        for (var v : voices) if (v.key.owner == owner) v.cancelled = true;
    }

    static void silence(long owner) {
        for (var v : voices) if (v.key.owner == owner && !v.isStopped())
            v.release(Minecraft.getInstance().getSoundManager());
    }

    static void one(long owner, String id, Vec3 at, double gain, double pitch, double range,
                    Bus bus, Priority priority, int cooldownTicks) {
        submit(owner, id, at, gain, pitch, range, bus, priority, false, cooldownTicks);
    }

    static void loop(long owner, String id, Vec3 at, double gain, double pitch, double range,
                     Bus bus, Priority priority) {
        submit(owner, id, at, gain, pitch, range, bus, priority, true, 0);
    }

    private static Voice lowestPriority() {
        Voice victim = voices.getFirst();
        for (var v : voices) if (v.score() < victim.score()) victim = v;
        return victim;
    }

    private static void submit(long owner, String id, Vec3 at, double gain, double pitch, double range,
                               Bus bus, Priority priority, boolean sustain, int rest) {
        if (!enabled || Minecraft.getInstance().options.getSoundSourceVolume(bus == Bus.COMBAT ? SoundSource.HOSTILE : SoundSource.AMBIENT) <= 0
                || gain <= .001 || bus.gain.get() <= 0 || at.distanceToSqr(listener) >= range*range) return;
        if (sustain) {
            for (var v : voices) {
                if (v.sustain && !v.isStopped() && !v.cancelled && v.key.owner == owner && v.key.id.equals(id)) {
                    v.update(at, gain, pitch, range);
                    return;
                }
            }
        }
        Key key = new Key(owner, id);
        if (tick < cooldown.getOrDefault(key, 0L)) return;
        if (voices.size() >= budget) {
            Voice victim = lowestPriority();
            double candidate = priority.ordinal() + Math.min(.95, gain * CinematicMix.rolloff(at.distanceTo(listener), range));
            if (candidate <= victim.score() + .05) return;
            victim.release(Minecraft.getInstance().getSoundManager());
            voices.remove(victim);
        }
        var v = new Voice(key, bus, priority, sustain, at, gain, pitch, range);
        voices.add(v);
        cooldown.put(key, tick + Math.max(sustain ? 8 : 1, rest));
    }

    private static final class Voice extends AbstractTickableSoundInstance implements CinematicAcoustics.Source {
        private final Key key;
        private final Priority priority;
        private final Bus bus;
        private final boolean sustain;
        private final boolean bass, horror;
        private final double trim, tuning;
        private boolean started, cancelled;
        private Vec3 point;
        private double gain, tone, range, distance, volumeNow, obstruction;
        private long touched, probeAt;
        private volatile float filter, reflection;

        Voice(Key key, Bus bus, Priority priority, boolean sustain, Vec3 point, double gain, double pitch, double range) {
            super(resolveEvent(key.id), bus == Bus.COMBAT ? SoundSource.HOSTILE : SoundSource.AMBIENT,
                    RandomSource.create(key.owner ^ key.id.hashCode()));
            this.key = key;
            this.bus = bus;
            this.priority = priority;
            this.sustain = looping = sustain;
            // Use a single attenuation law. OpenAL still spatializes the mono, absolute source.
            attenuation = Attenuation.NONE;
            String id = key.id;
            bass = priority == Priority.IMPACT || bus == Bus.THUNDER || id.contains("pulse")
                    || id.contains("heart") || id.contains("gravity") || id.endsWith("_loop")
                    || id.equals("unknown_realm.islands");
            horror = bus == Bus.WHISPERS || id.contains("growl") || id.contains("roar")
                    || id.contains("soul") || id.contains("breath") || id.contains("call");
            trim = .95 + random.nextFloat() * .05;
            tuning = .975 + random.nextFloat() * .05;
            update(point, gain, pitch, range);
            distance = point.distanceTo(listener);
            this.pitch = (float) pitch;
        }

        @Override public WeighedSoundEvents resolve(SoundManager manager) {
            var events = super.resolve(manager);
            if (events != null && sound != SoundManager.EMPTY_SOUND) {
                var last = previousSample.get(key.id);
                if (events.getWeight() > 1 && sound.getLocation().equals(last)) {
                    // Bounded even if a resource pack assigns every entry to the same file.
                    for (int i=0; i<32 && sound.getLocation().equals(last); i++) sound = events.getSound(random);
                }
                previousSample.put(key.id, sound.getLocation());
            }
            return events;
        }

        void update(Vec3 point, double gain, double pitch, double range) {
            this.point = point;
            this.gain = gain;
            tone = pitch;
            this.range = range;
            touched = tick;
        }

        double score() {
            if (cancelled || isStopped() || sustain && touched < tick-1) return -1;
            // Preserve the phase of the two beds as they crossfade at the aperture.
            // Interactions and impacts can still preempt them, even at the lowest budget.
            double continuity = sustain && (key.id.equals("unknown_realm.wind") || key.id.equals("gateway.ambient_loop"))
                    ? .61 : 0;
            return priority.ordinal() + Math.min(.95, continuity + gain * CinematicMix.rolloff(distance, range));
        }

        void mix(Minecraft mc) {
            x = point.x;
            y = point.y;
            z = point.z;
            double metres = listener.distanceTo(point);
            double doppler = CinematicMix.doppler(distance-metres);
            distance = metres;
            if (probes > 0 && tick >= probeAt && distance > 1 && !cancelled) {
                --probes;
                probeAt = tick + (distance > 48 ? 16 : 9);
                var hit = level.clip(new ClipContext(listener, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
                obstruction = hit.getType() == HitResult.Type.BLOCK && hit.getLocation().distanceToSqr(point) > .36 ? .67 : 0;
            }
            double muffled = mc.player.isUnderWater() ? .94 : obstruction;
            filter += (float)((muffled-filter)*(started ? .29 : 1));
            reflection = (float)Math.min(1, room + .18 * filter + .19 * distance/range);
            double mix = gain * bus.gain.get() * trim * CinematicMix.rolloff(distance, range) * (1 - .58*filter);
            if (bass && REDUCE_BASS.get()) mix *= .52;
            if (horror && REDUCE_HORROR.get()) mix *= .24;
            if (priority.ordinal() < Priority.INTERACTION.ordinal()) mix *= duck;
            if (cancelled || sustain && touched < tick) mix = 0;
            double compression = 1-AUDIO_RANGE.get();
            mix /= 1 + 2.2*compression*mix;
            double speed = cancelled ? .72 : !sustain ? 1 : mix > volumeNow ? .19 : .30;
            volumeNow += (mix-volumeNow)*speed;
            if (duck < .05 && priority.ordinal() < Priority.INTERACTION.ordinal()) volumeNow = mix;
            pitch += (float)((Math.clamp(tone*tuning*doppler*(1-.075*filter), .52, 1.93)-pitch)*(started ? .36 : 1));
        }

        void apply(SoundManager manager, double limiter) {
            if (isStopped()) return;
            volume = (float)(volumeNow*limiter);
            if (volumeNow < .001 && (cancelled || sustain && touched < tick || distance >= range)) {
                release(manager);
            } else if (!started && !isStopped()) {
                manager.play(this);
                started = true;
            }
        }

        void release(SoundManager manager) {
            stop();
            if (started) manager.stop(this);
        }

        @Override public boolean canStartSilent() { return true; }
        @Override public void tick() { /* Advanced once by the shared client tick. */ }
        @Override public float muffling() { return filter; }
        @Override public float reverb() { return reflection; }
    }
}
