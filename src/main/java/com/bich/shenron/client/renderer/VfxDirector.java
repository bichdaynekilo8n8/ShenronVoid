package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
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
        boolean benchmarkLegacy;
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
        if (definition == null || (definition.shared() == null) != (options == null)
                || startedAt < 0 || startedAt > level.getGameTime() + 12000) return false;
        Objects.requireNonNull(attachment, "attachment");
        int duration = options != null && options.duration() > 0 ? options.duration() : definition.duration();
        boolean continuous = options != null && options.playback() == SharedVfx.Playback.CONTINUOUS;
        if (!continuous && level.getGameTime() - startedAt >= duration) {
            remember(key, revision, true);
            retire(ACTIVE.remove(key), true);
            return false;
        }
        var instance = ACTIVE.get(key);
        if (instance == null && ACTIVE.size() >= INSTANCES_LIMIT) return false;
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
            retire(ACTIVE.remove(key), true);
            if (instance == null) NativeSprites.stop(key);
        }
        else if (instance != null && instance.fadeStart == Long.MAX_VALUE) {
            instance.fadeStart = level.getGameTime();
            instance.fadeTicks = Math.min(200, fadeTicks);
            if (instance.shared != null) {
                NativeSprites.fade(key, instance.fadeStart, instance.fadeTicks);
                CinematicLights.stop(key);
            }
            consumeSound(instance);
        } else if (instance == null) NativeSprites.fade(key, level.getGameTime(), Math.min(200, fadeTicks));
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
        return level == world ? ACTIVE.values() : java.util.List.of();
    }

    static void benchmarkMode(Key key, boolean legacy) {
        var instance = ACTIVE.get(key);
        if (instance != null) instance.benchmarkLegacy = legacy;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        bind(mc.level);
        if (world == null || mc.isPaused() || tick == world.getGameTime()) return;
        tick = world.getGameTime();
        NativeSprites.tick(world);
        BurstEmitter.tick(world, mc.gameRenderer.getMainCamera().getPosition());
        for (boolean critical : new boolean[]{true, false}) {
            BURSTS.forEach((key, burst) -> {
                if (BurstEmitter.impact(key.cue) == critical)
                    BurstEmitter.play(world, key.cue, key.owner, key.beat, burst.point, burst.axis, burst.reduced);
            });
        }
        BURSTS.clear();
        ACTIVE.values().removeIf(instance -> {
            if (!advance(instance)) return false;
            retire(instance, instance.fadeTicks > 0 || instance.current == null
                    || VfxRegistry.get(instance.key.effect) == null
                    || instance.shared != null && instance.shared.targetRemoved(world));
            return true;
        });
        REVISIONS.entrySet().removeIf(entry -> entry.getValue().expires < tick && !ACTIVE.containsKey(entry.getKey()));
    }

    private static boolean advance(Instance instance) {
        var definition = VfxRegistry.get(instance.key.effect);
        if (definition == null || (definition.shared() == null) != (instance.shared == null)
                || instance.release(tick) <= 0) return true;
        if (instance.shared == null ? tick - instance.start >= definition.duration()
                : instance.shared.expired(definition, tick - instance.start) || instance.shared.targetRemoved(world)) return true;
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
            if (definition.sound() != null && tick - instance.start <= 1)
                BuiltInRegistries.SOUND_EVENT.getOptional(definition.sound()).ifPresent(sound ->
                        world.playLocalSound(sample.position().x, sample.position().y, sample.position().z,
                                sound, SoundSource.HOSTILE, 1, 1, false));
        }
        return false;
    }

    private static void retire(Instance instance, boolean cancel) {
        if (instance == null || instance.shared == null) return;
        if (cancel) NativeSprites.stop(instance.key);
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
        ACTIVE.clear();
        REVISIONS.clear();
        BURSTS.clear();
        if (world != null) NativeSprites.clear();
        VfxBenchmark.reset();
        SharedVfxPreview.reset();
        BurstEmitter.clear(level);
        world = level;
        tick = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { bind(null); }

    private VfxDirector() {}
}
