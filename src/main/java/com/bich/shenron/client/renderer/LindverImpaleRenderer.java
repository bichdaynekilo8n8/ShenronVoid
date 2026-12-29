package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverImpalePacket;
import com.bich.shenron.combat.LindverImpalePacket.Stage;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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
import org.joml.Quaternionf;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** The weapon follows the rendered rig. Captives and throw impacts follow server transitions. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverImpaleRenderer {
    private static final int INK = 0x331049, CRIMSON = 0xe64a85, VIOLET = 0xa36bff, SILVER_PINK = 0xffdced;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double TURN = Math.PI * (3 - Math.sqrt(5));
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
        if (level == null || level != Minecraft.getInstance().level || !CinematicRenderPipeline.translucent(event)
                || (RIGS.isEmpty() && PINS.isEmpty() && THROWS.isEmpty() && BURSTS.isEmpty())) return;
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        boolean reduced = CinematicMaterials.reduced();
        var buffers = CinematicMaterials.SHEETS;
        var pose = new PoseStack();
        var ribbon = buffers.getBuffer(CinematicMaterials.FLOW);
        for (var track : RIGS.values()) {
            if (visible(track, event, eye, now)) weaponRibbon(ribbon, pose, track, eye, now);
        }
        for (var track : THROWS.values()) {
            LivingEntity victim = victim(track.cue);
            if (victim == null) continue;
            Vec3 at = throwHead(track, victim, partial);
            Vec3 tail = track.trail.peekFirst();
            if (tail != null && visible(event, eye, at, tail, 1.5)) throwRibbon(ribbon, pose, track, at, eye);
        }
        buffers.endBatch(CinematicMaterials.FLOW);

        var mesh = buffers.getBuffer(SILVER);
        for (var track : RIGS.values()) {
            if (!visible(track, event, eye, now)) continue;
            if (track.current.pose == LindverLateSkillRules.IMPALE_RUSH) rush(mesh, pose, track, eye, now, reduced);
            if (track.current.pose == LindverLateSkillRules.IMPALE_THROW)
                lance(mesh, pose, track.current.grip.subtract(eye), track.current.tip.subtract(eye), .52, now);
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
            if (visible(event, eye, at, at, 2.4)) pin(mesh, pose, cue, victim, at, eye, now, reduced);
        }
        for (var track : THROWS.values()) {
            LivingEntity victim = victim(track.cue);
            if (victim == null) continue;
            Vec3 at = throwHead(track, victim, partial);
            if (visible(event, eye, at, at, 2)) {
                throwCore(mesh, pose, track, at, eye);
                axisRing(mesh, pose, at.subtract(eye).subtract(track.cue.axis().scale(.35)), track.cue.axis(),
                        .39 + victim.getBbWidth() * .22, .034, now * .08, color(.74, VIOLET), reduced ? 12 : 20);
            }
        }
        for (var cue : BURSTS.values()) {
            if (visible(event, eye, cue.point(), cue.point(), 3))
                impact(mesh, pose, cue, eye, Math.max(0, now - cue.tick()) / life(cue.stage()), reduced);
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

    private static void weaponRibbon(VertexConsumer out, PoseStack pose, Track track, Vec3 eye, double now) {
        Weapon previous = null;
        for (var sample : track.history) {
            if (previous != null && sample.time - previous.time < 2.7) {
                double fade = Math.clamp(1 - (now - sample.time) / 6, 0, 1);
                Vec3 a = previous.tip.subtract(eye), b = sample.tip.subtract(eye);
                CinematicMaterials.ribbon(out, pose, a, b, Vec3.ZERO, .31 * fade, .24 * fade, .2F, .89F,
                        color(.62 * fade, INK), color(.96 * fade, CRIMSON));
            }
            previous = sample;
        }
    }

    private static void throwRibbon(VertexConsumer out, PoseStack pose, ThrowTrack track, Vec3 at, Vec3 eye) {
        Vec3 previous = null;
        int size = track.trail.size(), index = 0;
        for (var sample : track.trail) {
            Vec3 point = ++index == size ? at.subtract(eye) : sample.subtract(eye);
            if (previous != null && previous.distanceToSqr(point) < 20) {
                double fade = index / (double) size;
                CinematicMaterials.ribbon(out, pose, previous, point, Vec3.ZERO, .35 * fade, .42 * fade,
                        .12F, .8F, color(.62 * fade, INK), color(.88 * fade, CRIMSON));
            }
            previous = point;
        }
    }

    private static void throwCore(VertexConsumer out, PoseStack pose, ThrowTrack track, Vec3 at, Vec3 eye) {
        Vec3 previous = null;
        int size = track.trail.size(), index = 0;
        for (Vec3 sample : track.trail) {
            Vec3 next = ++index == size ? at.subtract(eye) : sample.subtract(eye);
            double glow = index / (double) size;
            if (previous != null && previous.distanceToSqr(next) < 20)
                line(out, pose, previous, next, .076 * glow, color(.94 * glow, SILVER_PINK));
            previous = next;
        }
    }

    private static void rush(VertexConsumer out, PoseStack pose, Track track, Vec3 eye, double now, boolean reduced) {
        var sample = track.current;
        var cue = RUSHES.get(track.actor.getUUID());
        double age = Math.max(0, now - (cue == null ? track.first : cue.tick())) * track.actor.getAccelerationMultiplier();
        double buildup = Math.clamp((age + .5) / 3.2, .15, 1);
        Vec3 axis = sample.tip.subtract(sample.grip).normalize();
        Vec3 a = sample.grip.subtract(eye), b = sample.tip.subtract(eye);
        lance(out, pose, a, b.add(axis.scale(.22 + buildup * .56)), buildup, now);
        Vec3 across = perpendicular(axis), above = axis.cross(across).normalize();
        int coils = reduced ? 3 : 5;
        for (int i = 0; i < coils; i++) {
            double f = (age * .34 + i / (double) coils) % 1;
            Vec3 node = a.lerp(b, f);
            axisRing(out, pose, node, axis, .23 + .21 * f, .046, now * .19,
                    color(buildup * (.75 + .24 * f), i % 2 == 0 ? SILVER_PINK : CRIMSON), 12);
            double theta = i * TURN + age * .6;
            Vec3 orbit = across.scale(Math.cos(theta)).add(above.scale(Math.sin(theta)));
            boundedBolt(out, pose, node.add(orbit.scale(.44 + .19 * (1 - buildup))),
                    node.add(axis.scale(.40)).add(orbit.scale(.15)), i + (long) age * 37, 3,
                    .034, .085, color(.72 * buildup, SILVER_PINK));
        }
        var first = track.history.peekFirst();
        Vec3 movement = first == null ? Vec3.ZERO : sample.origin.subtract(first.origin);
        double speed = movement.length();
        if (speed < .40) return;
        Vec3 heading = movement.normalize();
        Vec3 lead = sample.origin.add(0, track.actor.getBbHeight() * .53, 0).subtract(eye);
        int rings = reduced ? 2 : 4;
        for (int i = 0; i < rings; i++) {
            double f = (i + .2 + age * .35) % rings / rings;
            Vec3 center = lead.add(heading.scale(.62 - f * Math.min(speed + .5, 5.4)));
            axisRing(out, pose, center, heading, .66 + .70 * f, .078 * (1 - f), now * .22,
                    color((1 - f) * .79, i % 2 == 0 ? CRIMSON : SILVER_PINK), reduced ? 12 : 20);
        }
    }

    private static void pin(VertexConsumer out, PoseStack pose, LindverImpalePacket cue, LivingEntity victim,
                            Vec3 at, Vec3 eye, double now, boolean reduced) {
        Vec3 center = at.subtract(eye);
        double pulse = .80 + .18 * Math.sin((now - cue.tick()) * .38);
        double radius = .31 + victim.getBbWidth() * .54, y = victim.getBbHeight() * .31;
        axisRing(out, pose, center.add(0, y, 0), UP, radius, .060, now * .09,
                color(pulse, CRIMSON), reduced ? 16 : 22);
        axisRing(out, pose, center.subtract(0, y, 0), UP, radius * .93, .050, -now * .13,
                color(pulse * .88, SILVER_PINK), reduced ? 16 : 22);
        var rig = RIGS.get(cue.actor());
        if (rig != null && rig.current != null && rig.current.pose == LindverLateSkillRules.IMPALE_HOLD
                && now - rig.current.time < 2 && rig.current.tip.distanceToSqr(at) < 38) {
            var tip = rig.current.tip.subtract(eye);
            line(out, pose, tip, center, .073, color(pulse * .90, CRIMSON));
            boundedBolt(out, pose, tip, center, cue.cast() + (long) now / 3 * 41, 5, .048, .15,
                    color(pulse, SILVER_PINK));
        }
        for (int i = 0; i < (reduced ? 3 : 5); i++) {
            double angle = i * TURN + now * .054;
            Vec3 start = center.add(Math.cos(angle) * radius, -y, Math.sin(angle) * radius);
            Vec3 end = center.add(Math.cos(angle + .93) * radius, y, Math.sin(angle + .93) * radius);
            boundedBolt(out, pose, start, end, i + (long) now / 4, 3, .039, .09, color(pulse * .90, SILVER_PINK));
        }
    }

    private static void impact(VertexConsumer out, PoseStack pose, LindverImpalePacket cue, Vec3 eye,
                               double progress, boolean reduced) {
        if (progress >= 1) return;
        boolean collision = cue.stage() == Stage.COLLISION;
        Vec3 normal = cue.axis();
        Vec3 origin = cue.point().subtract(eye).add(normal.scale(collision ? .12 : 0));
        double fade = (1 - progress) * (1 - progress);
        double reach = (collision ? 1.67 : cue.stage() == Stage.THROW ? .98 : .93);
        double radius = .19 + reach * (1 - fade);
        axisRing(out, pose, origin, normal, radius, .092, cue.cast(), color(fade, CRIMSON), reduced ? 14 : 24);
        axisRing(out, pose, origin.add(normal.scale(.17)), normal, radius * .68, .059, 0,
                color(fade, SILVER_PINK), reduced ? 12 : 18);
        Vec3 across = perpendicular(normal), vertical = normal.cross(across).normalize();
        int sparks = reduced ? 5 : 10;
        for (int i = 0; i < sparks; i++) {
            double a = i * TURN + cue.cast() * .61;
            double outward = collision ? .45 + (i % 3) * .28 : (i % 5 - 2) * .42;
            Vec3 ray = across.scale(Math.cos(a)).add(vertical.scale(Math.sin(a))).add(normal.scale(outward)).normalize();
            Vec3 root = origin.add(ray.scale(.23 + progress * reach));
            Vec3 tail = root.add(ray.scale(reach * (.32 + .09 * (i % 3)) * (1 - progress)));
            boundedBolt(out, pose, root, tail, cue.cast() + i * 73L, 3, .045, .085,
                    color(fade, i % 2 == 0 ? SILVER_PINK : VIOLET));
        }
    }

    private static void lance(VertexConsumer out, PoseStack pose, Vec3 grip, Vec3 tip, double fade, double time) {
        if (tip.distanceToSqr(grip) < .014) return;
        Vec3 axis = tip.subtract(grip).normalize();
        Vec3 side = perpendicular(axis), other = side.cross(axis).normalize();
        Vec3 middle = grip.lerp(tip, .65);
        double width = .24 + .085 * Math.sin(time * .57);
        tri(out, pose, grip, middle.add(side.scale(width)), tip, color(fade * .62, CRIMSON));
        tri(out, pose, grip, middle.subtract(other.scale(width)), tip, color(fade * .48, VIOLET));
        line(out, pose, grip.lerp(tip, .20), tip, .076, color(fade * .97, SILVER_PINK));
    }

    private static Vec3 perpendicular(Vec3 axis) {
        Vec3 side = axis.cross(UP).normalize();
        return side.lengthSqr() < .01 ? new Vec3(1, 0, 0) : side;
    }

    private static void axisRing(VertexConsumer out, PoseStack pose, Vec3 center, Vec3 axis,
                                 double radius, double width, double spin, int tint, int segments) {
        if (width < .006 || axis.lengthSqr() < .01) return;
        pose.pushPose();
        pose.translate(center.x, center.y, center.z);
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) axis.x, (float) axis.y, (float) axis.z));
        pose.mulPose(Axis.YP.rotation((float) spin));
        ring(out, pose, radius, width, segments, 0, tint);
        pose.popPose();
    }
}
