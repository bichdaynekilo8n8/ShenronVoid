package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverAerialAssaultPacket;
import com.bich.shenron.combat.LindverAerialAssaultPacket.Frame;
import com.bich.shenron.combat.LindverAerialAssaultPacket.Stage;
import com.bich.shenron.combat.LindverAerialAssaultSystem;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.temporal.TemporalEntityTime;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Batched projectile meshes use verified server segments; wing ribbons use the animated rig. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverAerialAssaultRenderer {
    private static final int INK = 0x261045, VIOLET = 0xae66ff, AZURE = 0x78dfff, ICE = 0xe6f3ff;
    private static final double TURN = Math.PI * (3 - Math.sqrt(5));
    private static final double BLAST_RADIUS = LindverAerialAssaultSystem.BLAST_RADIUS;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int LIMIT = 48, WING_LIMIT = 12;
    private static final LinkedHashMap<Key, Shot> SHOTS = new LinkedHashMap<>();
    private static final LinkedHashMap<Key, Effect> LAUNCHES = new LinkedHashMap<>();
    private static final LinkedHashMap<Key, Effect> ENDS = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, Rig> RIGS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Key(UUID cast, int orb) {}
    private record Shot(int actor, UUID owner, Frame frame, Vec3 from, long seen, long actorTime, double blend) {
        Vec3 at(double now) {
            return from.lerp(frame.to(), Math.clamp((now - seen) / blend, 0, 1));
        }
    }
    private record Effect(Frame frame, long tick, Vec3 incoming, double settle) {}
    private record Orb(Vec3 head, Vec3 tail, Vec3 heading, double time, double scale) {}
    private record WingFrame(Vec3 origin, Vec3[] joints, double time, int pose) {}

    private static final class Rig {
        final LindverEntity actor;
        final ArrayDeque<WingFrame> trail = new ArrayDeque<>();
        final ArrayDeque<LindverPhantomRenderer.Frame> echoes = new ArrayDeque<>();
        WingFrame current;
        double echoTime = -100;

        Rig(LindverEntity actor) { this.actor = actor; }
    }

    private LindverAerialAssaultRenderer() {}

    static boolean isFlightPose(int pose) {
        return pose >= LindverLateSkillRules.AERIAL_ORBIT && pose <= LindverLateSkillRules.AERIAL_LAND;
    }

    static boolean collectWings(LindverEntity actor) {
        return !ShaderPackState.shadowPass() && actor.isAlive() && !actor.isInvisible() && isFlightPose(actor.getLateSkillPose())
                && actor.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 58 * 58;
    }

    static void wings(LindverEntity actor, float partial, Vec3[] joints) {
        reset(Minecraft.getInstance().level);
        if (level != actor.level() || joints == null) return;
        Vec3 origin = actor.getPosition(partial);
        for (int i = 0; i < joints.length; i++) if (joints[i] != null) joints[i] = joints[i].add(origin);
        double now = level.getGameTime() + partial;
        var rig = RIGS.get(actor.getId());
        if (rig == null || rig.actor != actor) {
            rig = new Rig(actor);
            put(RIGS, actor.getId(), rig, WING_LIMIT);
        }
        rig.current = new WingFrame(origin, joints, now, actor.getLateSkillPose());
        var last = rig.trail.peekLast();
        if (last != null && origin.distanceToSqr(last.origin) > 40) {
            rig.trail.clear();
            rig.echoes.clear();
            last = null;
        }
        if (last != null && now - last.time < .66) return;
        if (rig.trail.size() >= 8) rig.trail.removeFirst();
        rig.trail.addLast(rig.current);
    }

    static boolean capturePose(LindverEntity actor, Vec3 origin, float partial) {
        if (level != actor.level() || CinematicMaterials.reduced() || !collectWings(actor)
                || actor.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 34 * 34) return false;
        var rig = RIGS.get(actor.getId());
        double now = level.getGameTime() + partial;
        if (rig == null || rig.trail.isEmpty() || now - rig.echoTime < 3
                || rig.trail.getFirst().origin.distanceToSqr(origin) < 1.02) return false;
        rig.echoTime = now;
        return true;
    }

    static void pose(LindverEntity actor, Vec3 origin, float[] points) {
        var rig = RIGS.get(actor.getId());
        if (rig == null || rig.actor != actor) return;
        if (rig.echoes.size() >= 2) rig.echoes.removeFirst();
        rig.echoes.add(new LindverPhantomRenderer.Frame(origin, rig.echoTime, points));
    }

    @SubscribeEvent
    public static void receive(LindverAerialAssaultPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        long now = level.getGameTime();
        if (packet.tick() > now + 8 || now - packet.tick() > 14) return;
        LindverEntity owner = level.getEntity(packet.actor()) instanceof LindverEntity caster ? caster : null;
        long clock = owner == null ? now : TemporalEntityTime.time(owner);
        for (Frame frame : packet.frames()) {
            var key = new Key(packet.cast(), frame.id());
            var old = SHOTS.get(key);
            if (ENDS.containsKey(key)) continue;
            switch (frame.stage()) {
                case LAUNCH, FLIGHT -> {
                    if (frame.stage() == Stage.LAUNCH)
                        LAUNCHES.putIfAbsent(key, new Effect(frame, now, frame.to(), 0));
                    if (old != null && frame.travel() <= old.frame.travel()) continue;
                    Vec3 from = old == null ? frame.from() : old.at(now);
                    // Packet cadence sets interpolation duration. Both ends are server-verified positions.
                    double blend = Math.clamp(from.distanceTo(frame.to()) / 1.42, .65, 3);
                    put(SHOTS, key, new Shot(packet.actor(), owner == null ? null : owner.getUUID(), frame, from, now, clock, blend), LIMIT);
                }
                case CANCEL, IMPACT, DASH_HIT, LAND -> {
                    SHOTS.remove(key);
                    if (frame.stage() == Stage.CANCEL) LAUNCHES.remove(key);
                    Vec3 from = old == null ? frame.from() : old.at(now);
                    double settle = frame.stage() == Stage.IMPACT && from.distanceToSqr(frame.to()) > .10 ? .75 : 0;
                    put(ENDS, key, new Effect(frame, now, from, settle), LIMIT);
                    if (now - packet.tick() <= 3 && frame.stage() != Stage.CANCEL) {
                        long serial = packet.cast().getLeastSignificantBits() ^ Long.rotateLeft(frame.id(), 29) ^ frame.stage().ordinal();
                        var normal = frame.face() != null ? Vec3.atLowerCornerOf(frame.face().getNormal())
                                : frame.stage() == Stage.LAND ? new Vec3(0, 1, 0) : frame.heading().reverse();
                        if (LindverRenderer.standalone(level, packet.actor())) {
                BossCombatVfx.impact(level, BossCombatVfx.owner(level, packet.actor()), serial, now,
                                frame.to(), normal, frame.face() != null || frame.stage() == Stage.LAND,
                                .78, 1.25, SharedVfx.Profile.SHADOW);
            }
                    }
                }
            }
        }
        while (LAUNCHES.size() > LIMIT) LAUNCHES.pollFirstEntry();
    }

    private static <K,V> void put(LinkedHashMap<K,V> map, K key, V value, int limit) {
        if (map.size() >= limit && !map.containsKey(key)) map.pollFirstEntry();
        map.put(key, value);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        SHOTS.values().removeIf(shot -> stale(shot, now));
        LAUNCHES.values().removeIf(effect -> now - effect.tick >= 9);
        ENDS.values().removeIf(effect -> now - effect.tick >= 23);
        RIGS.values().removeIf(rig -> rig.actor.isRemoved() || !rig.actor.isAlive() || now - rig.current.time > 7);
        for (var rig : RIGS.values()) {
            rig.trail.removeIf(frame -> now - frame.time >= 7);
            rig.echoes.removeIf(frame -> now - frame.time() >= 8);
        }
    }

    private static boolean stale(Shot shot, long now) {
        if (now - shot.seen <= 10) return false;
        return shot.owner == null || !(level.getEntity(shot.actor) instanceof LindverEntity owner)
                || !shot.owner.equals(owner.getUUID()) || !owner.isAlive() || !isFlightPose(owner.getLateSkillPose())
                || TemporalEntityTime.time(owner) - shot.actorTime > 10;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        SHOTS.clear();
        LAUNCHES.clear();
        ENDS.clear();
        RIGS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (level == null || level != Minecraft.getInstance().level || !CinematicRenderPipeline.translucent(event)
                || (SHOTS.isEmpty() && LAUNCHES.isEmpty() && ENDS.isEmpty() && RIGS.isEmpty())) return;
        var eye = event.getCamera().getPosition();
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean reduced = CinematicMaterials.reduced();
        var pose = new PoseStack();
        var batches = CinematicMaterials.SHEETS;
        var visibleOrbs = new ArrayList<Orb>(SHOTS.size());
        for (var shot : SHOTS.values()) {
            Vec3 at = shot.at(now);
            double trail = Math.max(0, shot.frame.travel() - at.distanceTo(shot.frame.to()));
            collectOrb(visibleOrbs, event, eye, shot.frame, at, trail, now, 1, reduced);
        }
        for (var hit : ENDS.values()) {
            double age = now - hit.tick;
            if (hit.settle <= 0 || age >= hit.settle) continue;
            Vec3 at = hit.incoming.lerp(hit.frame.to(), Math.clamp(age / hit.settle, 0, 1));
            double trail = Math.max(0, hit.frame.travel() - at.distanceTo(hit.frame.to()));
            collectOrb(visibleOrbs, event, eye, hit.frame, at, trail, now, .9, reduced);
        }
        var core = batches.getBuffer(VoidOrbMesh.ORB_CORE);
        for (var orb : visibleOrbs) {
            if (orb.head.lengthSqr() < .2) continue;
            push(pose, orb.head);
            VoidOrbMesh.orient(pose, orb.heading);
            pose.mulPose(Axis.ZP.rotation((float) (orb.time * .24)));
            VoidOrbMesh.homingCore(core, pose, orb.scale * (.36 + .029 * Math.sin(orb.time * .61)));
            pose.popPose();
        }
        batches.endBatch(VoidOrbMesh.ORB_CORE);

        var ribbons = batches.getBuffer(CinematicMaterials.FLOW);
        for (var orb : visibleOrbs)
            CinematicMaterials.ribbon(ribbons, pose, orb.head, orb.tail, Vec3.ZERO, .55, .03, 0, 1,
                    color(.82, AZURE), color(.19, INK));
        for (var rig : RIGS.values()) if (visible(rig, event, eye))
            wingRibbons(ribbons, pose, rig, eye, now);
        batches.endBatch(CinematicMaterials.FLOW);

        var halo = batches.getBuffer(VoidOrbMesh.ORB_HALO);
        for (var orb : visibleOrbs) if (orb.head.lengthSqr() >= .2) {
            CinematicMaterials.mistCard(halo, pose, orb.head, Vec3.ZERO, .69, .69, orb.time * .12,
                    color(.54, VIOLET), LightTexture.FULL_BRIGHT);
            CinematicMaterials.mistCard(halo, pose, orb.head, Vec3.ZERO, .54, .54, orb.time * -.15,
                    color(.42, AZURE), LightTexture.FULL_BRIGHT);
            Vec3 glare = orb.head.subtract(orb.head.normalize().scale(.29));
            CinematicMaterials.mistCard(halo, pose, glare, Vec3.ZERO, .32, .32, 0,
                    color(.79, ICE), LightTexture.FULL_BRIGHT);
        }
        for (var flash : LAUNCHES.values()) {
            Vec3 at = flash.frame.to();
            double t = (now - flash.tick) / 7;
            if (t < 0 || t >= 1 || !visible(event, eye, at, at, 2)) continue;
            CinematicMaterials.mistCard(halo, pose, at.subtract(eye).add(flash.frame.heading().scale(.32)),
                    Vec3.ZERO, .53 + .38 * t, .53 + .38 * t, now * .13, color(.77 * (1 - t), AZURE),
                    LightTexture.FULL_BRIGHT);
        }
        for (var hit : ENDS.values()) {
            if (hit.frame.stage() != Stage.IMPACT) continue;
            Vec3 at = hit.frame.to();
            double t = (now - hit.tick - hit.settle) / 13;
            if (t < 0 || t >= 1 || !visible(event, eye, at, at, 3)) continue;
            Vec3 origin = at.subtract(eye).add(impactAxis(hit.frame).scale(.35 + .23 * t));
            double fade = 1 - t;
            CinematicMaterials.mistCard(halo, pose, origin, Vec3.ZERO, .57 + 1.36 * t, .57 + 1.36 * t,
                    hit.frame.id() + now * .17, color(.83 * fade, VIOLET), LightTexture.FULL_BRIGHT);
            CinematicMaterials.mistCard(halo, pose, origin, Vec3.ZERO, .49 + .42 * t, .52 + .54 * t,
                    -now * .12, color(.94 * fade * fade, ICE), LightTexture.FULL_BRIGHT);
        }
        batches.endBatch(VoidOrbMesh.ORB_HALO);

        var mesh = batches.getBuffer(SILVER);
        for (var orb : visibleOrbs) {
            VoidOrbMesh.trailCore(mesh, pose, orb.head, orb.tail, .122, .012, color(.98, ICE), color(.06, AZURE));
            if (orb.head.lengthSqr() < .2) continue;
            push(pose, orb.head);
            VoidOrbMesh.orient(pose, orb.heading);
            pose.mulPose(Axis.ZP.rotation((float) (-orb.time * .27)));
            VoidOrbMesh.homingShell(mesh, pose, orb.scale * .54, orb.time, .95, !reduced && orb.head.lengthSqr() < 24 * 24);
            pose.popPose();
        }
        int echoes = 6;
        for (var rig : RIGS.values()) {
            if (!visible(rig, event, eye)) continue;
            wingsMesh(mesh, pose, rig, eye, now, reduced);
            if (!reduced) for (var echo : rig.echoes) {
                double age = now - echo.time();
                if (echoes > 0 && age > .55 && age < 8) {
                    echoes--;
                    LindverPhantomRenderer.silhouette(mesh, pose, echo, echo.origin().subtract(eye),
                            color(.29 * (1 - age / 8), VIOLET), 0);
                }
            }
        }
        for (var flash : LAUNCHES.values()) if (visible(event, eye, flash.frame.to(), flash.frame.to(), 2))
            launch(mesh, pose, flash.frame, eye, (now - flash.tick) / 9, reduced);
        for (var hit : ENDS.values()) if (hit.frame.stage() != Stage.CANCEL && visible(event, eye, hit.frame.to(), hit.frame.to(), 3.2))
            impact(mesh, pose, hit.frame, eye, (now - hit.tick - hit.settle) / 18, reduced);
        batches.endBatch(SILVER);

        var wave = batches.getBuffer(CinematicMaterials.WAVE);
        for (var hit : ENDS.values()) {
            if (hit.frame.face() != Direction.UP || !visible(event, eye, hit.frame.to(), hit.frame.to(), 3)) continue;
            double t = (now - hit.tick - hit.settle) / 14;
            if (t >= 0 && t < 1)
                CinematicMaterials.ground(wave, pose, hit.frame.to().subtract(eye).add(0, .045, 0),
                        .3 + (BLAST_RADIUS - .3) * ease(t), color((1 - t) * .86, AZURE), LightTexture.FULL_BRIGHT);
        }
        batches.endBatch(CinematicMaterials.WAVE);
    }

    private static void collectOrb(ArrayList<Orb> result, RenderLevelStageEvent event, Vec3 eye,
                                   Frame frame, Vec3 head, double travel, double now, double scale, boolean reduced) {
        Vec3 tail = head.subtract(frame.heading().scale(Math.min(reduced ? 6 : 9.4, travel)));
        if (visible(event, eye, head, tail, .85))
            result.add(new Orb(head.subtract(eye), tail.subtract(eye), frame.heading(), now + frame.id() * 3.4, scale));
    }

    private static boolean visible(Rig rig, RenderLevelStageEvent event, Vec3 eye) {
        var last = rig.trail.peekFirst();
        return rig.current != null && !rig.actor.isRemoved() && !rig.actor.isInvisible() && isFlightPose(rig.actor.getLateSkillPose())
                && visible(event, eye, rig.current.origin, last == null ? rig.current.origin : last.origin, 6);
    }

    private static boolean visible(RenderLevelStageEvent event, Vec3 eye, Vec3 a, Vec3 b, double pad) {
        double range = LindverAerialAssaultPacket.VIEW;
        return a.distanceToSqr(eye) < range * range && (event.getFrustum() == null
                || event.getFrustum().isVisible(new AABB(a, b).inflate(pad)));
    }

    private static void wingRibbons(VertexConsumer out, PoseStack pose, Rig rig, Vec3 eye, double now) {
        WingFrame previous = null;
        for (var current : rig.trail) {
            if (previous != null && current.time - previous.time < 2.7) {
                double fade = Math.clamp(1 - (now - current.time) / 6, 0, 1);
                for (int i = 4; i <= 9; i += 5) {
                    Vec3 a = previous.joints[i], b = current.joints[i];
                    if (a == null || b == null || a.distanceToSqr(b) > 30) continue;
                    CinematicMaterials.ribbon(out, pose, a.subtract(eye), b.subtract(eye), Vec3.ZERO,
                            .24 * fade, .28 * fade, .07F, .93F, color(fade * .50, VIOLET), color(fade * .80, AZURE));
                }
            }
            previous = current;
        }
    }

    private static void wingsMesh(VertexConsumer out, PoseStack pose, Rig rig, Vec3 eye, double now, boolean reduced) {
        var current = rig.current;
        double fade = Math.clamp(1 - (now - current.time) / 4, 0, 1);
        WingFrame previous = null;
        for (var sample : rig.trail) {
            if (previous != null && sample.time - previous.time < 2.7) {
                double trace = Math.clamp(1 - (now - sample.time) / 5.5, 0, 1);
                for (int i = 4; i <= 9; i += 5) {
                    Vec3 a = previous.joints[i], b = sample.joints[i];
                    if (a == null || b == null || a.distanceToSqr(b) > 30) continue;
                    VoidOrbMesh.trailCore(out, pose, a.subtract(eye), b.subtract(eye), .074 * trace, .119 * trace,
                            color(.56 * trace, VIOLET), color(.81 * trace, AZURE));
                }
            }
            previous = sample;
        }
        for (int side = 0; side <= 5; side += 5) for (int i = 1; i < 5; i++) {
            Vec3 from = current.joints[side + i - 1], to = current.joints[side + i];
            if (from == null || to == null) continue;
            double beat = .55 + .38 * Math.sin(i * 1.28 - now * .47);
            VoidOrbMesh.trailCore(out, pose, from.subtract(eye), to.subtract(eye), .084, .061,
                    color(fade * beat, VIOLET), color(fade * beat, ICE));
        }
        var first = rig.trail.peekFirst();
        if (first == null) return;
        Vec3 travel = current.origin.subtract(first.origin);
        double distance = travel.length();
        if (distance < .65) return;
        Vec3 heading = travel.normalize();
        Vec3 center = current.origin.subtract(eye).add(0, rig.actor.getBbHeight() * .55, 0);
        int waves = reduced ? 2 : 3;
        boolean dash = current.pose == LindverLateSkillRules.AERIAL_DASH;
        for (int i = 0; i < waves; i++) {
            double u = (now * (dash ? .42 : .21) + i) % waves / waves;
            Vec3 at = center.subtract(heading.scale(.28 + u * Math.min(distance, 6)));
            axisRing(out, pose, at, heading, .73 + u * (dash ? 1.29 : .95),
                    .068 * (1 - u), color(fade * (1 - u) * (dash ? .67 : .39), i == 1 ? VIOLET : ICE), 20);
        }
    }

    private static void launch(VertexConsumer out, PoseStack pose, Frame frame, Vec3 eye, double time, boolean reduced) {
        if (time < 0 || time >= 1) return;
        Vec3 at = frame.to().subtract(eye);
        double fade = (1 - time) * (1 - time);
        for (int i = 0; i < (reduced ? 2 : 3); i++) {
            Vec3 ringAt = at.add(frame.heading().scale(.14 + i * .18 + time * .9));
            double radius = (.43 + .54 * ease(time)) * (1 - i * .16);
            axisRing(out, pose, ringAt, frame.heading(), radius, .10 * (1 - time),
                    color(fade * .91, i == 0 ? ICE : AZURE), 22);
        }
    }

    private static void impact(VertexConsumer out, PoseStack pose, Frame frame, Vec3 eye, double time, boolean reduced) {
        if (time < 0 || time >= 1) return;
        double fade = (1 - time) * (1 - time);
        double size = frame.stage() == Stage.IMPACT ? BLAST_RADIUS : frame.stage() == Stage.LAND ? 1.55 : 1.28;
        Vec3 axis = impactAxis(frame);
        Vec3 center = frame.to().subtract(eye).add(axis.scale(frame.face() != null ? .09 : .025));
        double wave = .24 + (size - .24) * ease(Math.min(1, time * 1.55));
        axisRing(out, pose, center, axis, wave, .143 * fade, color(fade, ICE), reduced ? 20 : 34);
        axisRing(out, pose, center.add(axis.scale(.16 + time * .34)), axis, wave * .73, .110 * fade,
                color(fade * .93, VIOLET), reduced ? 16 : 26);
        if (frame.stage() != Stage.LAND && time < .63) {
            push(pose, center.add(axis.scale(.19 + time * .54)));
            VoidOrbMesh.orient(pose, axis);
            VoidOrbMesh.homingShell(out, pose, .31 + wave * .45, time * 17, fade, !reduced);
            pose.popPose();
        }
        Vec3 across = axis.cross(Math.abs(axis.y) > .9 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 up = axis.cross(across).normalize();
        for (int i = 0; i < (reduced ? 7 : 15); i++) {
            double angle = i * TURN + frame.id();
            double depth = frame.face() != null || frame.stage() == Stage.LAND ? .3 + .22 * (i % 4) : (i % 7 - 3) / 3.0;
            Vec3 ray = across.scale(Math.cos(angle)).add(up.scale(Math.sin(angle))).add(axis.scale(depth)).normalize();
            Vec3 head = center.add(ray.scale(.14 + wave * (.48 + (i % 4) * .12)));
            Vec3 tail = head.subtract(ray.scale(.31 + .26 * fade));
            Vec3 fin = head.add(across.scale(.11 + .034 * (i % 3))).subtract(ray.scale(.1));
            tri(out, pose, head, tail, fin, color(fade, i % 2 == 0 ? ICE : AZURE));
            line(out, pose, head, tail, .027, color(fade * .88, VIOLET));
        }
    }

    private static Vec3 impactAxis(Frame frame) {
        if (frame.face() != null) return Vec3.atLowerCornerOf(frame.face().getNormal());
        return frame.heading().lengthSqr() < .05 || frame.stage() == Stage.LAND ? UP : frame.heading().reverse();
    }

    private static double ease(double t) { return 1 - (1 - t) * (1 - t); }

    private static void push(PoseStack pose, Vec3 at) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
    }

    private static void axisRing(VertexConsumer out, PoseStack pose, Vec3 at, Vec3 axis,
                                 double radius, double width, int tint, int segments) {
        if (width < .007) return;
        push(pose, at);
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) axis.x, (float) axis.y, (float) axis.z));
        ring(out, pose, radius, width, segments, 0, tint);
        pose.popPose();
    }
}
