package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverImpalePacket;
import com.bich.shenron.combat.LindverImpalePacket.Stage;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** The weapon follows the rendered rig. Captives and throw impacts follow server transitions. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverImpaleRenderer {
    private static final int INK = 0x331049, CRIMSON = 0xe64a85, VIOLET = 0xa36bff, SILVER_PINK = 0xffdced;
    private static final int MAX_ACTORS = 12, MAX_BURSTS = 32;
    private static final LinkedHashMap<UUID, Track> RIGS = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, LindverImpalePacket> RUSHES = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, Pin> PINS = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, ThrowTrack> THROWS = new LinkedHashMap<>();
    private static final LinkedHashMap<BurstKey, LindverImpalePacket> BURSTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Weapon(Vec3 origin, Vec3 grip, Vec3 tip, double time, int pose) {}
    private record BurstKey(UUID actor, int cast, UUID victim, Stage stage) {}
    private record Pin(LindverImpalePacket cue, long received) {}

    private static final class Track {
        final LindverEntity actor;
        final ArrayDeque<Weapon> history = new ArrayDeque<>();
        final ArrayDeque<LindverPhantomRenderer.Frame> echoes = new ArrayDeque<>();
        Weapon current;
        double first, seen, lastEcho = -100;

        Track(LindverEntity actor, double first) {
            this.actor = actor;
            this.first = first;
        }
    }

    private static final class ThrowTrack {
        final LindverImpalePacket cue;
        final ArrayDeque<Vec3> trail = new ArrayDeque<>();
        long seen;

        ThrowTrack(LindverImpalePacket cue, long seen) {
            this.cue = cue;
            this.seen = seen;
            trail.add(cue.point());
        }
    }

    private LindverImpaleRenderer() {}

    static boolean isImpalePose(int pose) {
        return pose >= LindverLateSkillRules.IMPALE_RUSH && pose <= LindverLateSkillRules.IMPALE_THROW;
    }

    static boolean canSample(LindverEntity actor) {
        return actor.isAlive() && !actor.isInvisible() && isImpalePose(actor.getLateSkillPose())
                && actor.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 58 * 58;
    }

    static void sample(LindverEntity actor, float partial, Vec3 origin, Vec3 grip, Vec3 tip) {
        reset(Minecraft.getInstance().level);
        if (level != actor.level()) return;
        double now = level.getGameTime() + partial;
        int pose = actor.getLateSkillPose();
        var track = RIGS.get(actor.getUUID());
        if (track == null || track.actor != actor) {
            track = new Track(actor, now);
            putBounded(RIGS, actor.getUUID(), track, MAX_ACTORS);
        }
        if (track.current != null && track.current.pose != pose && pose == LindverLateSkillRules.IMPALE_RUSH) {
            track.history.clear();
            track.echoes.clear();
            track.first = now;
        }
        track.current = new Weapon(origin, grip, tip, now, pose);
        track.seen = now;
        if (pose != LindverLateSkillRules.IMPALE_RUSH) return;
        var last = track.history.peekLast();
        if (last != null && now - last.time < .48) return;
        if (last != null && (origin.distanceToSqr(last.origin) > 36 || now - last.time > 3)) track.history.clear();
        if (track.history.size() >= 9) track.history.removeFirst();
        track.history.addLast(track.current);
    }

    static boolean capturePose(LindverEntity actor, Vec3 origin, float partial) {
        if (level != actor.level() || actor.getLateSkillPose() != LindverLateSkillRules.IMPALE_RUSH
                || !canSample(actor) || CinematicMaterials.reduced()) return false;
        var track = RIGS.get(actor.getUUID());
        if (track == null || track.history.size() < 2 || level.getGameTime() + partial - track.lastEcho < 1.75
                || origin.distanceToSqr(track.history.getFirst().origin) < .42
                || actor.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 38 * 38) return false;
        track.lastEcho = level.getGameTime() + partial;
        return true;
    }

    static void pose(LindverEntity actor, Vec3 origin, float[] vertices) {
        var track = RIGS.get(actor.getUUID());
        if (track == null) return;
        if (track.echoes.size() >= 3) track.echoes.removeFirst();
        track.echoes.add(new LindverPhantomRenderer.Frame(origin, track.lastEcho, vertices));
    }

    @SubscribeEvent
    public static void receive(LindverImpalePacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        long now = level.getGameTime();
        switch (cue.stage()) {
            case RUSH -> {
                if (now - cue.tick() < 16) putBounded(RUSHES, cue.actor(), cue, MAX_ACTORS);
                return;
            }
            case PIN -> {
                var active = PINS.get(cue.victim());
                if (active == null || active.cue.tick() < cue.tick())
                    putBounded(PINS, cue.victim(), new Pin(cue, now), MAX_ACTORS);
            }
            case END_PIN -> {
                PINS.computeIfPresent(cue.victim(), (id, active) -> sameCast(active.cue, cue) ? null : active);
                return;
            }
            case THROW -> {
                PINS.computeIfPresent(cue.victim(), (id, active) -> sameCast(active.cue, cue) ? null : active);
                var active = THROWS.get(cue.victim());
                if (active == null || active.cue.tick() < cue.tick())
                    putBounded(THROWS, cue.victim(), new ThrowTrack(cue, now), MAX_ACTORS);
            }
            case THROW_STEP -> {
                var active = THROWS.get(cue.victim());
                if (active != null && sameCast(active.cue, cue)) addThrowPoint(active, cue.point());
                return;
            }
            case END_THROW, COLLISION -> {
                THROWS.computeIfPresent(cue.victim(), (id, active) -> sameCast(active.cue, cue) ? null : active);
                if (cue.stage() == Stage.END_THROW) return;
            }
            default -> { }
        }
        long age = now - cue.tick();
        if (age >= life(cue.stage()) || age < -5) return;
        var key = new BurstKey(cue.actor(), cue.cast(), cue.victim(), cue.stage());
        if (BURSTS.containsKey(key)) return;
        putBounded(BURSTS, key, cue, MAX_BURSTS);
        if (age < 4 && (cue.stage() == Stage.COLLISION || cue.stage() == Stage.HIT || cue.stage() == Stage.PULSE))
            if (LindverRenderer.standalone(level, cue.actorId())) {
                BossCombatVfx.impact(level, cue.actor(),
                    cue.cast() ^ Long.rotateLeft(cue.tick(), 15) ^ cue.victim().getLeastSignificantBits(),
                    cue.tick(), cue.point(), cue.axis().reverse(), cue.stage() == Stage.COLLISION,
                    cue.stage() == Stage.COLLISION ? .91 : .60, 1.14, SharedVfx.Profile.SHADOW);
            }
    }

    private static boolean sameCast(LindverImpalePacket a, LindverImpalePacket b) {
        return a.cast() == b.cast() && a.actor().equals(b.actor());
    }

    private static <K,V> void putBounded(LinkedHashMap<K,V> map, K key, V value, int limit) {
        if (map.size() >= limit && !map.containsKey(key)) map.pollFirstEntry();
        map.put(key, value);
    }

    private static int life(Stage stage) {
        return switch (stage) {
            case COLLISION -> 18;
            case PIN, HIT -> 14;
            case PULSE -> 11;
            default -> 10;
        };
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        RUSHES.values().removeIf(cue -> now - cue.tick() >= 16);
        RIGS.values().removeIf(track -> track.actor.isRemoved() || now - track.seen > 7);
        for (var track : RIGS.values()) {
            track.history.removeIf(frame -> now - frame.time >= 7);
            track.echoes.removeIf(frame -> now - frame.time() >= 7);
        }
        PINS.values().removeIf(pin -> now - pin.received > 5 && (victim(pin.cue) == null || !holding(pin.cue)));
        BURSTS.values().removeIf(cue -> now - cue.tick() >= life(cue.stage()));
        THROWS.values().removeIf(track -> advanceThrow(track, now));
    }

    private static boolean advanceThrow(ThrowTrack track, long now) {
        LivingEntity victim = victim(track.cue);
        if (victim == null) return now - track.seen > 5;
        if (!(level.getEntity(track.cue.actorId()) instanceof LindverEntity actor))
            return now - track.seen > 5;
        if (!actor.getUUID().equals(track.cue.actor()) || !actor.isAlive()) return true;
        track.seen = now;
        addThrowPoint(track, victim.getBoundingBox().getCenter());
        return false;
    }

    private static void addThrowPoint(ThrowTrack track, Vec3 point) {
        Vec3 last = track.trail.peekLast();
        if (last != null && last.distanceToSqr(point) > 36) track.trail.clear();
        if (last == null || (last.distanceToSqr(point) > .0025
                && point.subtract(last).dot(track.cue.axis()) >= -.03)) {
            if (track.trail.size() >= 7) track.trail.removeFirst();
            track.trail.addLast(point);
        }
    }

    private static Vec3 throwHead(ThrowTrack track, LivingEntity victim, float partial) {
        Vec3 now = victim.getPosition(partial).add(0, victim.getBbHeight() * .5, 0);
        Vec3 last = track.trail.peekLast();
        return last != null && now.subtract(last).dot(track.cue.axis()) < -.08 ? last : now;
    }

    private static LivingEntity victim(LindverImpalePacket cue) {
        return level.getEntity(cue.victimId()) instanceof LivingEntity entity && entity.isAlive()
                && entity.getUUID().equals(cue.victim()) ? entity : null;
    }

    private static boolean holding(LindverImpalePacket cue) {
        return level.getEntity(cue.actorId()) instanceof LindverEntity actor && actor.isAlive()
                && actor.getUUID().equals(cue.actor()) && actor.getLateSkillPose() == LindverLateSkillRules.IMPALE_HOLD;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        RIGS.clear();
        RUSHES.clear();
        PINS.clear();
        THROWS.clear();
        BURSTS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (level == null || level != Minecraft.getInstance().level || !SkillMeshes.frame(event)
                || (RIGS.isEmpty() && PINS.isEmpty() && THROWS.isEmpty() && BURSTS.isEmpty())) return;
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        boolean reduced = CinematicMaterials.reduced();
        var buffers = CinematicMaterials.SHEETS;
        var pose = new PoseStack();
        var mesh = buffers.getBuffer(SILVER);
        for (var track : RIGS.values()) {
            if (!visible(track, event, eye, now)) continue;
            if (!reduced) PhotonSkillVfx.trail(level, new SkillMeshes.Key(track.actor.getUUID(), 0, 11),
                    track.current.tip, 7, .16f, "textures/vfx/skills/trail_barrage.png");
            if (track.current.pose == LindverLateSkillRules.IMPALE_THROW || track.current.pose == LindverLateSkillRules.IMPALE_RUSH)
                SkillMeshes.beam(SkillMeshes.Asset.FIST_IMPULSE, track.actor.getUUID(), track.current.grip,
                        track.current.tip, .24, .82, now, SkillMeshes.Priority.CUE);
            if (!reduced) for (var echo : track.echoes) {
                double age = now - echo.time();
                if (age > .6 && age < 7)
                    LindverPhantomRenderer.silhouette(mesh, pose, echo, echo.origin().subtract(eye),
                            color((1 - age / 7) * .25, CRIMSON), 0);
            }
        }
        for (var pin : PINS.values()) {
            var cue = pin.cue;
            LivingEntity victim = victim(cue);
            if (victim == null || !holding(cue)) continue;
            Vec3 at = victim.getPosition(partial).add(0, victim.getBbHeight() * .5, 0);
            if (!visible(event, eye, at, at, 2.4)) continue;
            double radius = .31 + victim.getBbWidth() * .54;
            SkillMeshes.model(SkillMeshes.Asset.REFLECT_SHELL, cue, at, SkillMeshes.FORWARD,
                    radius, victim.getBbHeight() * .46, radius, .55, now - cue.tick(), SkillMeshes.Priority.CUE);
            var rig = RIGS.get(cue.actor());
            if (rig != null && rig.current != null && rig.current.pose == LindverLateSkillRules.IMPALE_HOLD
                    && now - rig.current.time < 2 && rig.current.tip.distanceToSqr(at) < 38)
                SkillMeshes.beam(SkillMeshes.Asset.GRASP_LINK, cue, rig.current.tip, at,
                        .11, .84, now - cue.tick(), SkillMeshes.Priority.BODY);
        }
        for (var track : THROWS.values()) {
            LivingEntity victim = victim(track.cue);
            if (victim == null) continue;
            Vec3 at = throwHead(track, victim, partial);
            if (!visible(event, eye, at, at, 2)) continue;
            if (!track.trail.isEmpty())
                SkillMeshes.beam(SkillMeshes.Asset.FIST_IMPULSE, track.cue, track.trail.getFirst(), at,
                        .21, .83, now - track.cue.tick(), SkillMeshes.Priority.CUE);
            double size = .39 + victim.getBbWidth() * .22;
            SkillMeshes.surface(SkillMeshes.Asset.GRASP_CONTACT, track.cue, at, track.cue.axis(),
                    size, size, .74, now - track.cue.tick(), SkillMeshes.Priority.BODY);
        }
        for (var cue : BURSTS.values()) {
            if (!visible(event, eye, cue.point(), cue.point(), 3)) continue;
            double age = Math.max(0, now - cue.tick());
            SkillMeshes.surface(SkillMeshes.Asset.FIST_HIT, cue, cue.point(), cue.axis(), 1.3, 1.3,
                    1 - age / life(cue.stage()), age, SkillMeshes.Priority.CUE);
        }
        buffers.endBatch(SILVER);
    }

    private static boolean visible(Track track, RenderLevelStageEvent event, Vec3 eye, double now) {
        if (track.current == null || track.actor.isRemoved() || !track.actor.isAlive() || now - track.seen >= 7) return false;
        var older = track.history.peekFirst();
        return visible(event, eye, track.current.origin, older == null ? track.current.tip : older.tip, 3);
    }

    private static boolean visible(RenderLevelStageEvent event, Vec3 eye, Vec3 head, Vec3 tail, double extra) {
        double range = LindverImpalePacket.RANGE;
        return head.distanceToSqr(eye) < range * range && (event.getFrustum() == null
                || event.getFrustum().isVisible(new AABB(head, tail).inflate(extra)));
    }

}
