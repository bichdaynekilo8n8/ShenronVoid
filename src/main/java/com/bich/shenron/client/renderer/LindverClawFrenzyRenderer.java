package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverClawFrenzyPacket;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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
                || !SkillMeshes.frame(event)) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var pose = new PoseStack();
        VertexConsumer mesh = buffers.getBuffer(SILVER);
        int ghostBudget = 6;
        for (var entry : TRACKS.entrySet()) {
            Track track = entry.getValue();
            if (!visible(entry.getKey(), track, event, eye)) continue;
            var sample = track.newest;
            if (sample != null && now - sample.time < 2 && !CinematicMaterials.reduced())
                for (int finger = 1; finger <= 3; finger++)
                    PhotonSkillVfx.trail(level, new SkillMeshes.Key(entry.getKey(), sample.stage, finger),
                            sample.sockets[finger], 5, .10f, "textures/vfx/skills/trail_barrage.png");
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
            var cue = strike.packet;
            double age = Math.max(0, now - cue.tick());
            double opacity = Math.pow(Math.max(0, 1 - age / strike.life()), 1.55);
            for (var curve : strike.curves) {
                double reach = curve.a.distanceTo(curve.d);
                SkillMeshes.model(SkillMeshes.Asset.WARDEN_CLAW, curve, curve.at(.5), curve.d.subtract(curve.a),
                        reach * .52, .28, reach * .35, opacity, age, SkillMeshes.Priority.BODY);
            }
            if (cue.contact() != null)
                SkillMeshes.surface(SkillMeshes.Asset.BARRAGE_IMPACT, cue, cue.contact(),
                        Vec3.directionFromRotation(0, cue.yaw()).reverse(), .78, .78, opacity, age, SkillMeshes.Priority.BODY);
            if (cue.stage() == 4) {
                double radius = cue.reach() * Math.clamp(age / 13, 0, 1);
                SkillMeshes.ground(SkillMeshes.Asset.AWAKENING_SHOCK, cue, cue.feet().add(0, .08, 0),
                        radius, radius, opacity, age, SkillMeshes.Priority.CUE);
            }
        }
        buffers.endBatch(SILVER);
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

}
