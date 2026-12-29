package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverClawFrenzyPacket;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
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

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Per-talon trails from the animated rig, with separate authoritative strike contacts. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverClawFrenzyRenderer {
    private static final int INK = 0x351344, VIOLET = 0xb663ff, LILAC = 0xdcbcfc, WHITE = 0xffedff;
    private static final int MAX_TRACKS = 12, MAX_STRIKES = 32, MAX_SAMPLES = 12;
    private static final double TRAIL_TICKS = 5.5, GHOST_TICKS = 7;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final LinkedHashMap<UUID, Track> TRACKS = new LinkedHashMap<>();
    private static final LinkedHashMap<StrikeId, Strike> STRIKES = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Sample(double time, int stage, Vec3[] sockets) {}
    private record StrikeId(UUID actor, long tick, int stage) {}
    private record Curve(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3 at(double t) {
            double r = 1 - t;
            return a.scale(r * r * r).add(b.scale(3 * r * r * t)).add(c.scale(3 * r * t * t)).add(d.scale(t * t * t));
        }
    }
    private record Strike(LindverClawFrenzyPacket packet, Curve[] curves, AABB bounds) {
        int life() { return packet.stage() == 4 ? 25 : 11; }
    }

    private static final class Track {
        final int id;
        final ArrayDeque<Sample> samples = new ArrayDeque<>();
        final ArrayDeque<LindverPhantomRenderer.Frame> echoes = new ArrayDeque<>();
        Sample newest, older;
        double seen;

        Track(int id) { this.id = id; }
    }

    private LindverClawFrenzyRenderer() {}

    static boolean canSample(LindverEntity actor) {
        return actor.isAlive() && !actor.isInvisible() && actor.getClawStage() > 0
                && actor.getMidSkillPose() >= com.bich.shenron.combat.LindverMidSkillRules.CLAW_ONE
                && actor.getMidSkillPose() <= com.bich.shenron.combat.LindverMidSkillRules.CLAW_LAND
                && actor.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 64 * 64;
    }

    static void sample(LindverEntity actor, float partial, Vec3[] sockets) {
        reset(Minecraft.getInstance().level);
        if (level != actor.level()) return;
        double time = level.getGameTime() + partial;
        Track track = TRACKS.get(actor.getUUID());
        if (track == null || track.id != actor.getId()) {
            if (TRACKS.size() >= MAX_TRACKS) TRACKS.pollFirstEntry();
            track = new Track(actor.getId());
            TRACKS.put(actor.getUUID(), track);
        }
        track.seen = time;
        int stage = actor.getClawStage();
        Sample last = track.newest;
        if (last != null && last.stage == stage && time - last.time < .40) return;
        if (last != null && sockets[0].distanceToSqr(last.sockets[0]) > 12) track.samples.clear();
        if (last != null && last.stage == stage && sockets[2].distanceToSqr(last.sockets[2]) < .0025) return;
        track.older = last;
        track.newest = new Sample(time, stage, sockets);
        if (track.samples.size() == MAX_SAMPLES) track.samples.removeFirst();
        track.samples.addLast(track.newest);
    }

    static boolean capturePose(LindverEntity actor, float partial) {
        if (level != actor.level() || !canSample(actor) || CinematicMaterials.reduced()) return false;
        Track track = TRACKS.get(actor.getUUID());
        if (track == null || track.older == null || track.older.stage != track.newest.stage
                || track.newest.sockets[2].distanceToSqr(track.older.sockets[2]) < .075) return false;
        var previous = track.echoes.peekLast();
        double gap = Math.max(3, 2.5 * actor.getAccelerationMultiplier());
        return actor.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 32 * 32
                && (previous == null || level.getGameTime() + partial - previous.time() >= gap);
    }

    static void pose(LindverEntity actor, Vec3 origin, float[] vertices) {
        Track track = TRACKS.get(actor.getUUID());
        if (track == null) return;
        if (track.echoes.size() == 3) track.echoes.removeFirst();
        track.echoes.addLast(new LindverPhantomRenderer.Frame(origin, level.getGameTime(), vertices));
    }

    @SubscribeEvent public static void receive(LindverClawFrenzyPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        var id = new StrikeId(cue.actor(), cue.tick(), cue.stage());
        if (STRIKES.containsKey(id) || level.getGameTime() - cue.tick() >= (cue.stage() == 4 ? 25 : 11)) return;
        if (STRIKES.size() == MAX_STRIKES) STRIKES.pollFirstEntry();
        AABB bounds = new AABB(cue.feet(), cue.contact() == null ? cue.feet() : cue.contact()).inflate(cue.reach() + 1);
        STRIKES.put(id, new Strike(cue, curves(cue), bounds));
        if (cue.contact() != null && level.getGameTime() - cue.tick() < 4)
            if (LindverRenderer.standalone(level, cue.entityId())) {
                BossCombatVfx.impact(level, cue.actor(), cue.tick() ^ (long) cue.stage() << 50, cue.tick(), cue.contact(),
                    Vec3.directionFromRotation(0, cue.yaw()).reverse(), false, cue.stage() == 4 ? .96 : .62,
                    cue.stage() == 4 ? 1.7 : .9, SharedVfx.Profile.SHADOW);
            }
    }

    private static Curve[] curves(LindverClawFrenzyPacket cue) {
        var track = TRACKS.get(cue.actor());
        Sample sample = track != null && track.id == cue.entityId() ? track.newest : null;
        boolean usable = sample != null && sample.stage == cue.stage() && Math.abs(sample.time - cue.tick()) < 5
                && sample.sockets[0].distanceToSqr(cue.feet()) < 20;
        Vec3 forward = Vec3.directionFromRotation(0, cue.yaw());
        Vec3 side = new Vec3(forward.z, 0, -forward.x);
        Vec3 swipe = switch (cue.stage()) {
            case 1 -> side.add(0, -.48, 0).add(forward.scale(.42));
            case 2 -> side.scale(-1).add(0, .36, 0);
            case 3 -> forward.add(side.scale(.28)).add(0, .05, 0);
            default -> forward.scale(.46).add(side.scale(.37)).add(0, -1, 0);
        };
        Vec3 motion = swipe.normalize();
        if (usable && track.older != null && track.older.stage == sample.stage) {
            Vec3 nativeMotion = sample.sockets[2].subtract(track.older.sockets[2]);
            if (nativeMotion.lengthSqr() > .022) motion = nativeMotion.normalize().lerp(motion, .22).normalize();
        }
        boolean finale = cue.stage() == 4;
        double length = Math.min(cue.reach(), cue.height() * (finale ? 1.06 : cue.stage() == 3 ? .69 : .87));
        var curves = new Curve[3];
        for (int i = 0; i < curves.length; i++) {
            Vec3 tip = usable ? sample.sockets[i + 1] : cue.feet().add(0, cue.height() * (.60 + i * .027), 0)
                    .add(side.scale(-.56 + i * .22)).add(forward.scale(.83));
            Vec3 wrist = usable ? sample.sockets[0] : cue.feet().add(0, cue.height() * .64, 0).subtract(side.scale(.68));
            Vec3 outward = tip.subtract(wrist).normalize();
            Vec3 bow = outward.add(forward.scale(.37)).normalize();
            double spread = (i - 1) * (finale ? .22 : .12);
            Vec3 start = tip.subtract(motion.scale(length * .46)).add(UP.scale(-spread * .48));
            Vec3 end = tip.add(motion.scale(length * .58)).add(bow.scale(.21)).add(UP.scale(spread));
            curves[i] = new Curve(start, start.add(motion.scale(length * .36)).add(bow.scale(length * .42)),
                    end.subtract(motion.scale(length * .34)).add(bow.scale(length * .27)), end);
        }
        return curves;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        TRACKS.values().removeIf(t -> now - t.seen > 8);
        STRIKES.values().removeIf(s -> now - s.packet.tick() >= s.life());
        for (var track : TRACKS.values()) {
            track.samples.removeIf(s -> now - s.time > TRAIL_TICKS + 1);
            track.echoes.removeIf(s -> now - s.time() > GHOST_TICKS);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        TRACKS.clear();
        STRIKES.clear();
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (level == null || level != Minecraft.getInstance().level || TRACKS.isEmpty() && STRIKES.isEmpty()
                || !CinematicRenderPipeline.translucent(event)) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var pose = new PoseStack();
        VertexConsumer ribbons = buffers.getBuffer(CinematicMaterials.RIBBON);
        for (var entry : TRACKS.entrySet()) {
            if (visible(entry.getKey(), entry.getValue(), event, eye)) trail(ribbons, pose, entry.getValue(), eye, now);
        }
        for (Strike strike : STRIKES.values()) if (visible(strike, event, eye, now))
            ribbons(ribbons, pose, strike, eye, now, null);
        buffers.endBatch(CinematicMaterials.RIBBON);

        VertexConsumer mesh = buffers.getBuffer(SILVER);
        int ghostBudget = 6;
        for (var entry : TRACKS.entrySet()) {
            Track track = entry.getValue();
            if (!visible(entry.getKey(), track, event, eye)) continue;
            for (var ghost : track.echoes) {
                if (ghostBudget <= 0) break;
                ghostBudget--;
                double age = now - ghost.time();
                if (age <= .6 || age >= GHOST_TICKS) continue;
                LindverPhantomRenderer.silhouette(mesh, pose, ghost, ghost.origin().subtract(eye),
                        color((1 - age / GHOST_TICKS) * .24, VIOLET), 0);
            }
        }
        for (Strike strike : STRIKES.values()) {
            if (!visible(strike, event, eye, now)) continue;
            ribbons(null, pose, strike, eye, now, mesh);
            double age = Math.max(0, now - strike.packet.tick());
            if (strike.packet.contact() != null) contact(mesh, pose, strike.packet.contact().subtract(eye), age, strike.packet.stage() == 4);
            if (strike.packet.stage() == 4) finisher(mesh, pose, strike, eye, age);
        }
        buffers.endBatch(SILVER);

        VertexConsumer wave = buffers.getBuffer(CinematicMaterials.WAVE);
        for (Strike strike : STRIKES.values()) {
            if (strike.packet.stage() != 4 || !visible(strike, event, eye, now)) continue;
            double u = Math.clamp((now - strike.packet.tick()) / 13, 0, 1);
            CinematicMaterials.ground(wave, pose, strike.packet.feet().subtract(eye).add(0, .08, 0),
                    Math.max(.2, strike.packet.reach() * u), color((1 - u) * .66, VIOLET), LightTexture.FULL_BRIGHT);
        }
        buffers.endBatch(CinematicMaterials.WAVE);
    }

    private static boolean visible(UUID actor, Track track, RenderLevelStageEvent event, Vec3 eye) {
        return level.getEntity(track.id) instanceof LindverEntity entity && entity.getUUID().equals(actor)
                && entity.isAlive() && !entity.isInvisible() && entity.distanceToSqr(eye) < 68 * 68
                && (event.getFrustum() == null || event.getFrustum().isVisible(entity.getBoundingBox().inflate(5)));
    }

    private static boolean visible(Strike strike, RenderLevelStageEvent event, Vec3 eye, double now) {
        return now - strike.packet.tick() < strike.life()
                && eye.distanceToSqr(strike.packet.feet()) < LindverClawFrenzyPacket.RANGE * LindverClawFrenzyPacket.RANGE
                && (event.getFrustum() == null || event.getFrustum().isVisible(strike.bounds));
    }

    private static void trail(VertexConsumer out, PoseStack pose, Track track, Vec3 eye, double now) {
        Sample last = null;
        for (Sample next : track.samples) {
            if (last != null && next.stage == last.stage && next.time - last.time <= 3) {
                double fade = Math.clamp(1 - (now - next.time) / TRAIL_TICKS, 0, 1);
                double previous = Math.clamp(1 - (now - last.time) / TRAIL_TICKS, 0, 1);
                for (int i = 1; i <= 3; i++) {
                    Vec3 a = last.sockets[i].subtract(eye), b = next.sockets[i].subtract(eye);
                    double width = next.stage == 4 ? .16 : .10;
                    CinematicMaterials.ribbon(out, pose, a, b, Vec3.ZERO, width * previous, width * fade,
                            0, 1, color(previous * .86, VIOLET), color(fade, WHITE));
                }
            }
            last = next;
        }
    }

    private static void ribbons(VertexConsumer out, PoseStack pose, Strike strike, Vec3 eye, double now, VertexConsumer mesh) {
        double age = Math.max(0, now - strike.packet.tick());
        boolean finale = strike.packet.stage() == 4;
        double alpha = Math.pow(Math.max(0, 1 - age / (finale ? 18 : 9)), 1.55);
        int steps = CinematicMaterials.reduced() ? 8 : 15;
        for (Curve curve : strike.curves) {
            Vec3 last = curve.a.subtract(eye);
            for (int i = 1; i <= steps; i++) {
                double t = i / (double) steps;
                Vec3 next = curve.at(t).subtract(eye);
                double taper = Math.sin(Math.PI * (i - .5) / steps);
                double width = (finale ? .32 : .20) * taper;
                if (out != null) {
                    CinematicMaterials.ribbon(out, pose, last, next, Vec3.ZERO, width, width,
                            (i - 1F) / steps, (float) t, color(alpha, VIOLET), color(alpha, LILAC));
                } else {
                    line(mesh, pose, last, next, .76 * width, color(alpha * .72, INK));
                    line(mesh, pose, last, next, .36 * width, color(alpha * taper * .83, VIOLET));
                    line(mesh, pose, last, next, .12 * width, color(alpha * taper, WHITE));
                    if (finale && i % 3 == 0) {
                        Vec3 tear = next.add(Math.sin(t * 28) * .21, .21 + .17 * taper, -.13);
                        tri(mesh, pose, last, next, tear, color(alpha * .55, VIOLET));
                    }
                }
                last = next;
            }
        }
    }

    private static void contact(VertexConsumer out, PoseStack pose, Vec3 at, double age, boolean finale) {
        int count = finale ? 12 : 6;
        double fade = Math.max(0, 1 - age / (finale ? 13 : 8));
        for (int i = 0; i < count; i++) {
            double a = i * 2.39996;
            Vec3 outward = new Vec3(Math.cos(a), .21 + i % 4 * .31, Math.sin(a));
            Vec3 start = at.add(outward.scale(.06 + age * .07));
            Vec3 end = at.add(outward.scale((finale ? .73 : .46) + age * .11));
            boundedBolt(out, pose, start, end, i, 3, .030, .10, color(fade, i % 3 == 0 ? VIOLET : WHITE));
        }
    }

    private static void finisher(VertexConsumer out, PoseStack pose, Strike strike, Vec3 eye, double age) {
        Vec3 origin = strike.packet.feet().subtract(eye).add(0, .094, 0);
        pose.pushPose();
        pose.translate(origin.x, origin.y, origin.z);
        double t = Math.clamp(age / 17, 0, 1), fade = (1 - t) * (1 - t);
        double radius = strike.packet.reach() * (.21 + .79 * (1 - (1 - t) * (1 - t)));
        ring(out, pose, radius, .079, 38, 0, color(fade * .94, LILAC));
        ring(out, pose, radius * .77, .034, 26, age * .05, color(fade, VIOLET));
        for (int i = 0; i < 9; i++) {
            double angle = i * 2.39996;
            Vec3 root = new Vec3(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            Vec3 tear = root.scale(.63).add(0, .18 + .45 * (1 - t), 0);
            line(out, pose, root, tear, .038, color(fade * .87, i % 2 == 0 ? WHITE : VIOLET));
        }
        pose.popPose();
    }
}
