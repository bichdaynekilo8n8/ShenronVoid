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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** Batched projectile meshes use verified server segments; wing ribbons use the animated rig. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverAerialAssaultRenderer {
    private static final int INK = 0x261045, VIOLET = 0xae66ff, AZURE = 0x78dfff, ICE = 0xe6f3ff;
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
    private record Orb(Object key, Vec3 head, Vec3 tail, Vec3 heading, double time, double scale) {}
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
        if (level == null || level != Minecraft.getInstance().level || !SkillMeshes.frame(event)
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
        for (var orb : visibleOrbs) {
            double size = orb.scale * .54;
            SkillMeshes.model(SkillMeshes.Asset.ORB_CORE, orb.key, orb.head, orb.heading, size, size, size,
                    .95, orb.time, SkillMeshes.Priority.CUE);
            SkillMeshes.beam(SkillMeshes.Asset.ABSORPTION_FLOW, orb.key, orb.tail, orb.head,
                    .13, .69, orb.time, SkillMeshes.Priority.BODY);
        }
        int echoes = 6;
        for (var rig : RIGS.values()) {
            if (!visible(rig, event, eye)) continue;
            for (int joint = 4; joint <= 9; joint += 5) {
                Vec3 tip = rig.current.joints[joint];
                if (tip != null) PhotonSkillVfx.trail(level, new SkillMeshes.Key(rig.actor.getUUID(), 0, joint),
                        tip, 6, .22f, "textures/vfx/skills/trail_barrage.png");
            }
            if (!reduced) for (var echo : rig.echoes) {
                double age = now - echo.time();
                if (echoes > 0 && age > .55 && age < 8) {
                    echoes--;
                    LindverPhantomRenderer.silhouette(batches.getBuffer(SILVER), pose, echo, echo.origin().subtract(eye),
                            color(.29 * (1 - age / 8), VIOLET), 0);
                }
            }
        }
        batches.endBatch(SILVER);
        for (var flash : LAUNCHES.values()) {
            double t = (now - flash.tick) / 9;
            SkillMeshes.surface(SkillMeshes.Asset.ORB_BURST, flash, flash.frame.to(), flash.frame.heading(),
                    .34 + t, .34 + t, 1 - t, now - flash.tick, SkillMeshes.Priority.BODY);
        }
        for (var hit : ENDS.values()) {
            double age = now - hit.tick - hit.settle;
            if (hit.frame.stage() == Stage.CANCEL || age < 0 || age >= 18) continue;
            double radius = .3 + (BLAST_RADIUS - .3) * SharedVfx.Easing.EASE_OUT.apply(age / 14);
            Vec3 axis = impactAxis(hit.frame);
            SkillMeshes.surface(SkillMeshes.Asset.BARRAGE_IMPACT, hit, hit.frame.to().add(axis.scale(.04)),
                    axis, radius, radius, 1 - age / 18, age, SkillMeshes.Priority.CUE);
        }
    }

    private static void collectOrb(ArrayList<Orb> result, RenderLevelStageEvent event, Vec3 eye,
                                   Frame frame, Vec3 head, double travel, double now, double scale, boolean reduced) {
        Vec3 tail = head.subtract(frame.heading().scale(Math.min(reduced ? 6 : 9.4, travel)));
        if (visible(event, eye, head, tail, .85))
            result.add(new Orb(frame, head, tail, frame.heading(), now + frame.id() * 3.4, scale));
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

    private static Vec3 impactAxis(Frame frame) {
        if (frame.face() != null) return Vec3.atLowerCornerOf(frame.face().getNormal());
        return frame.heading().lengthSqr() < .05 || frame.stage() == Stage.LAND ? UP : frame.heading().reverse();
    }
}
