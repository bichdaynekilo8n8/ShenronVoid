package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

/** Client-thread owner of visual receipts and timeline instances. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class VfxDirector {
    public record Key(ResourceLocation effect, UUID owner, long cast) {}
    private record BurstKey(CombatBursts.Cue cue, Object owner, long beat) {}
    private record Burst(Vec3 point, Vec3 axis, boolean reduced) {}
    private record Revision(long sequence, long expires, boolean soundConsumed) {}

    static final class Instance {
        final Key key;
        final long seed;
        VfxAttachment attachment;
        VfxAttachment.Pose previous, current;
        long start;
        long fadeStart = Long.MAX_VALUE;
        int fadeTicks;
        boolean soundConsumed;
        VfxAttachment.ChannelSource channel;
        VfxAttachment.Frame frame;
        VfxTimeline.Phase phase = VfxTimeline.Phase.PREPARATION;
        long lastAge = -1;
        long refreshUntil = Long.MAX_VALUE;
        boolean ignition, fire, impact;
        CombatBursts.Cue burst;
        SkillMeshes.Asset volume;
        SharedVfxState shared;

        Instance(Key key, long seed) {
            this.key = key;
            this.seed = seed;
        }

        float release(double time) {
            if (time < fadeStart) return 1;
            return (float) Math.clamp(1 - (time - fadeStart) / fadeTicks, 0, 1);
        }
    }

    private static final int INSTANCES_LIMIT = 64;
    private static final LinkedHashMap<Key, Instance> ACTIVE = new LinkedHashMap<>();
    private static final LinkedHashMap<Key, Revision> REVISIONS = new LinkedHashMap<>();
    private static final LinkedHashMap<BurstKey, Burst> BURSTS = new LinkedHashMap<>();
    private static ClientLevel world;
    private static long tick = Long.MIN_VALUE;

    /** Upserts a server snapshot using a monotonic revision and a start time on the level clock. */
    public static boolean update(ClientLevel level, Key key, long revision, long startedAt, long seed,
                                 VfxAttachment attachment) {
        return update(level, key, revision, startedAt, seed, attachment, null);
    }

    static boolean updateShared(ClientLevel level, Key key, long revision, long startedAt, long seed,
                                VfxAttachment attachment, SharedVfx.Options options) {
        return update(level, key, revision, startedAt, seed, attachment, Objects.requireNonNull(options));
    }

    private static boolean update(ClientLevel level, Key key, long revision, long startedAt, long seed,
                                  VfxAttachment attachment, SharedVfx.Options options) {
        if (!acceptLevel(level) || !newer(key, revision)) return false;
        var definition = VfxRegistry.get(key.effect);
        if (definition == null || definition.channel() != null || (definition.shared() == null) != (options == null)
                || startedAt < 0 || startedAt > level.getGameTime() + 12000) return false;
        Objects.requireNonNull(attachment, "attachment");
        int duration = options != null && options.duration() > 0 ? options.duration() : definition.duration();
        boolean continuous = options != null && options.playback() == SharedVfx.Playback.CONTINUOUS;
        if (!continuous && level.getGameTime() - startedAt >= duration) {
            remember(key, revision, true);
            retire(ACTIVE.remove(key));
            return false;
        }
        var instance = ACTIVE.get(key);
        if (instance == null && ACTIVE.size() >= INSTANCES_LIMIT) {
            if (!critical(definition)) return false;
            for (var entries = ACTIVE.values().iterator(); entries.hasNext();) {
                var visual = entries.next();
                if (visual.channel != null || critical(VfxRegistry.get(visual.key.effect))) continue;
                entries.remove();
                retire(visual);
                break;
            }
            if (ACTIVE.size() >= INSTANCES_LIMIT) return false;
        }
        boolean late = level.getGameTime() - startedAt > 1;
        remember(key, revision, late);
        if (instance == null) {
            instance = new Instance(key, seed);
            instance.soundConsumed = REVISIONS.get(key).soundConsumed;
            ACTIVE.put(key, instance);
        }
        if (late) instance.soundConsumed = true;
        instance.start = startedAt;
        instance.attachment = attachment;
        if (options != null) {
            if (instance.shared == null) instance.shared = new SharedVfxState(options);
            else instance.shared.correct(options);
        }
        return true;
    }

    /** Fade an existing cast or retire it immediately when fadeTicks is zero. */
    public static void stop(ClientLevel level, Key key, long revision, int fadeTicks) {
        if (!acceptLevel(level) || !newer(key, revision)) return;
        remember(key, revision, true);
        var instance = ACTIVE.get(key);
        if (fadeTicks <= 0) {
            retire(ACTIVE.remove(key));
            if (instance == null) VfxRenderBackend.stop(key);
        }
        else if (instance != null && instance.fadeStart == Long.MAX_VALUE) {
            instance.fadeStart = level.getGameTime();
            instance.fadeTicks = Math.min(200, fadeTicks);
            if (instance.shared != null) {
                CinematicLights.stop(key);
            }
            consumeSound(instance);
        } else if (instance == null) VfxRenderBackend.stop(key);
    }

    static boolean burst(ClientLevel level, CombatBursts.Cue cue, Object owner, long beat,
                         Vec3 point, Vec3 axis, boolean reduced) {
        if (owner == null || !acceptLevel(level)) return false;
        var key = new BurstKey(cue, owner, beat);
        if (BURSTS.containsKey(key)) return true;
        if (BURSTS.size() >= 96) {
            if (!BurstEmitter.impact(cue)) return false;
            var pending = BURSTS.keySet().iterator();
            while (pending.hasNext()) {
                if (BurstEmitter.impact(pending.next().cue)) continue;
                pending.remove();
                break;
            }
            if (BURSTS.size() >= 96) return false;
        }
        BURSTS.put(key, new Burst(point, axis, reduced));
        return true;
    }

    static void stopBurst(CombatBursts.Cue cue, Object owner) {
        BURSTS.keySet().removeIf(key -> key.cue == cue && key.owner.equals(owner));
        BurstEmitter.stop(cue, owner);
    }

    static Iterable<Instance> instances(ClientLevel level) {
        return level != null && level == world ? ACTIVE.values() : java.util.List.of();
    }

    static void sustain(ClientLevel level, Key key, long revision, VfxAttachment source, SharedVfx.Options options) {
        var current = ACTIVE.get(key);
        long start = current == null ? revision : current.start;
        if (updateShared(level, key, revision, start, SharedVfx.seed(key), source, options))
            ACTIVE.get(key).refreshUntil = revision + 2;
    }

    static void snapshot(ClientLevel level, Key key, long revision, long startedAt,
                         VfxAttachment source, SharedVfx.Options options) {
        var current = ACTIVE.get(key);
        long start = current == null ? startedAt : current.start;
        if (updateShared(level, key, revision, start, SharedVfx.seed(key), source, options))
            ACTIVE.get(key).refreshUntil = level.getGameTime() + Math.min(8, options.duration());
    }

    private static boolean critical(VfxDefinition definition) {
        return definition != null && definition.shared() != null && definition.shared().library() != null
                && definition.shared().library().critical();
    }

    static boolean decorationRoom() {
        return ACTIVE.size() < INSTANCES_LIMIT * 2 / 3;
    }

    static boolean tracking(Key key, net.minecraft.world.entity.Entity entity) {
        var current = ACTIVE.get(key);
        return current != null && current.attachment instanceof VfxAttachment.Bone bone && bone.entity() == entity;
    }

    static void track(ClientLevel level, Key key, VfxAttachment attachment, VfxAttachment.ChannelSource source) {
        if (!acceptLevel(level)) return;
        var definition = VfxRegistry.get(key.effect);
        if (definition == null || definition.channel() == null) return;
        if (ACTIVE.size() >= INSTANCES_LIMIT && !ACTIVE.containsKey(key)) {
            var victim = ACTIVE.values().stream().filter(i -> i.channel == null).findFirst().orElse(null);
            if (victim == null) return;
            retire(ACTIVE.remove(victim.key));
        }
        var instance = new Instance(key, SharedVfx.seed(key));
        instance.start = key.cast;
        instance.channel = source;
        instance.attachment = attachment;
        retire(ACTIVE.put(key, instance));
    }

    private static boolean advanceChannel(Instance i, VfxDefinition definition) {
        var channel = definition.channel();
        if (channel == null || VfxAttachment.detached(i.attachment, world)) return true;
        var frame = i.channel.frame(world, i.key.cast);
        if (frame == null || !frame.valid()) return true;
        var timeline = channel.timeline();
        long age = frame.age();
        if (age < i.lastAge || i.frame != null && i.frame.firing() && !frame.firing()) return false;
        if (i.burst != null && i.burst != channel.burst()) stopBurst(i.burst, i.key);
        i.burst = channel.burst();
        i.volume = channel.volume();
        var phase = timeline.phase(age);
        if (phase == VfxTimeline.Phase.CLEANUP) return true;
        // A packet may lag the local clock. Never anticipate a server release.
        if (!frame.firing() && age >= timeline.release()) phase = VfxTimeline.Phase.TELEGRAPH;
        boolean fresh = VfxTimeline.fresh(i.lastAge, age);
        i.ignition = i.lastAge < 0 && age <= 1 && !i.soundConsumed;
        i.fire = timeline.releaseEdge(i.lastAge, age, i.frame != null && i.frame.firing(), frame.firing());
        i.impact = (fresh || i.fire) && frame.firing() && timeline.pulse(age) && frame.origin().distanceToSqr(frame.end()) > .0001;
        i.lastAge = Math.max(i.lastAge, age);
        i.frame = frame;
        i.phase = phase;
        i.soundConsumed = true;
        var socket = i.attachment.sample(world);
        i.current = socket != null && socket.position().distanceToSqr(frame.origin()) < 4
                ? socket : new VfxAttachment.Pose(frame.origin(), 0);
        if (i.impact) CombatBursts.play(i.burst, i.key, i.key.cast + age,
                frame.end(), frame.origin().subtract(frame.end()));
        return false;
    }

    static void audio(ClientLevel level) {
        if (world != level) return;
        for (var instance : ACTIVE.values()) {
            var definition = VfxRegistry.get(instance.key.effect);
            if (definition == null) continue;
            if (instance.frame != null && definition.channel() != null)
                SpatialSoundController.channel(instance, definition.channel());
            else if (instance.ignition && instance.current != null && definition.sound() != null)
                SpatialSoundController.effect(instance.seed, definition.sound(), instance.current.position());
            instance.fire = instance.impact = instance.ignition = false;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        bind(mc.level);
        if (world == null || mc.isPaused() || tick == world.getGameTime()) return;
        tick = world.getGameTime();

        LindverSkillVfx.tick(world);
        FracturePresentationVfx.tick(world);
        ShenronCombatVfx.tick(world);
        ShenronCinematicVfx.tick(world);
        ACTIVE.values().removeIf(instance -> {
            if (!advance(instance)) return false;
            retire(instance);
            return true;
        });
        SharedVfxArt.tick(tick);
        BurstEmitter.tick(world, mc.gameRenderer.getMainCamera().getPosition());
        for (boolean critical : new boolean[]{true, false}) {
            BURSTS.forEach((key, burst) -> {
                if (BurstEmitter.impact(key.cue) == critical)
                    BurstEmitter.play(world, key.cue, key.owner, key.beat, burst.point, burst.axis, burst.reduced);
            });
        }
        BURSTS.clear();
        VfxRenderBackend.tick(world, ACTIVE.values());
        SpatialSoundController.tick(mc);
        REVISIONS.entrySet().removeIf(entry -> entry.getValue().expires < tick && !ACTIVE.containsKey(entry.getKey()));
    }

    private static boolean advance(Instance instance) {
        var definition = VfxRegistry.get(instance.key.effect);
        if (instance.refreshUntil < tick) return true;
        if (instance.channel != null) return definition == null || advanceChannel(instance, definition);
        if (definition == null || definition.channel() != null || (definition.shared() == null) != (instance.shared == null)
                || instance.release(tick) <= 0) return true;
        if (instance.shared == null ? tick - instance.start >= definition.duration()
                : instance.shared.expired(definition, tick - instance.start) || instance.shared.targetRemoved(world)) return true;
        if (VfxAttachment.detached(instance.attachment, world)) return true;
        var sample = instance.attachment.sample(world);
        if (sample == null || !Double.isFinite(sample.position().lengthSqr()) || !Float.isFinite(sample.yaw())) {
            // GeckoLib may not have evaluated a bone yet. Keep the lifetime but hide the layer.
            instance.previous = instance.current = null;
            return instance.attachment instanceof VfxAttachment.Actor
                    || instance.attachment instanceof VfxAttachment.Bone bone
                    && (bone.entity().isRemoved() || bone.entity().level() != world);
        }
        instance.previous = instance.current == null || instance.current.position().distanceToSqr(sample.position()) > 32 * 32
                ? sample : instance.current;
        instance.current = sample;
        if (instance.shared != null && tick >= instance.start)
            instance.shared.tick(world, definition, instance, tick);
        if (!instance.soundConsumed && tick >= instance.start) {
            consumeSound(instance);
            instance.ignition = definition.sound() != null && tick - instance.start <= 1;
        }
        return false;
    }

    private static void retire(Instance instance) {
        if (instance == null) return;
        instance.phase = VfxTimeline.Phase.CLEANUP;
        if (instance.burst != null) stopBurst(instance.burst, instance.key);
        SpatialSoundController.silence(instance.seed);
        VfxRenderBackend.stop(instance.key);
        CinematicLights.stop(instance.key);
    }

    private static boolean acceptLevel(ClientLevel level) {
        if (level == null || !CinematicRenderPipeline.mainView() || level != Minecraft.getInstance().level) return false;
        bind(level);
        return true;
    }

    static void bindPreview(ClientLevel level) { acceptLevel(level); }

    private static boolean newer(Key key, long revision) {
        var last = REVISIONS.get(key);
        return last == null || revision > last.sequence;
    }

    private static void consumeSound(Instance instance) {
        instance.soundConsumed = true;
        var last = REVISIONS.get(instance.key);
        if (last != null) REVISIONS.put(instance.key, new Revision(last.sequence, last.expires, true));
    }

    private static void remember(Key key, long revision, boolean soundConsumed) {
        if (!REVISIONS.containsKey(key) && REVISIONS.size() >= 2048) {
            var entries = REVISIONS.keySet().iterator();
            while (entries.hasNext()) {
                if (ACTIVE.containsKey(entries.next())) continue;
                entries.remove();
                break;
            }
        }
        var last = REVISIONS.get(key);
        REVISIONS.put(key, new Revision(revision, world.getGameTime() + 12000,
                soundConsumed || last != null && last.soundConsumed));
    }

    private static void bind(ClientLevel level) {
        if (level == world && (level == null || tick <= level.getGameTime())) return;
        ShenronCinematicVfx.clear(false);
        LindverSkillVfx.clear();
        FracturePresentationVfx.clear();
        ACTIVE.values().forEach(VfxDirector::retire);
        ACTIVE.clear();
        REVISIONS.clear();
        BURSTS.clear();
        if (world != null) {
            PhotonOdmEffects.clear();
            VfxRenderBackend.release();
            ShenronVisualBudget.clear();
        }
        VfxBenchmark.reset();
        SharedVfxPreview.reset();
        BurstEmitter.clear(level);
        world = level;
        tick = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void fog(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFogColor event) {
        ShenronCinematicVfx.fog(event);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ShenronCombatVfx.clear();
        bind(null);
    }

    private VfxDirector() {}
}
