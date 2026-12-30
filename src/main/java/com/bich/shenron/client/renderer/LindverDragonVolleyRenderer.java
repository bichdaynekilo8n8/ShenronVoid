package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverDragonVolleyPacket;
import com.bich.shenron.combat.LindverDragonVolleyPacket.Shot;
import com.bich.shenron.combat.LindverDragonVolleyPacket.State;
import com.bich.shenron.combat.LindverDragonVolleySystem;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.entity.LindverEntity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;


@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverDragonVolleyRenderer {
    private static final double RANGE_SQUARED = LindverDragonVolleyPacket.VIEW_DISTANCE * LindverDragonVolleyPacket.VIEW_DISTANCE;
    private static final double TAIL_LENGTH = 7.0;
    private static final int MAX_HEADS = 96, MAX_CASTERS = 16;
    private static final LinkedHashMap<Key, Flight> FLIGHTS = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, Charge> CHARGES = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, Flash> FLASHES = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, ZoneFrame> ZONES = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Key(int owner, int cast, int slot) {}
    private record Charge(int cast, int elapsed, long received) {}
    private record Flash(Vec3 at, Vec3 aim, AABB bounds, long received) {}
    private record ZoneVisual(LindverDragonVolleyPacket.Zone zone, AABB bounds) {}
    private record ZoneFrame(long received, long offset, List<ZoneVisual> visuals) {}
    private record Flight(Key key, Shot shot, AABB bounds, long received) {
        double arrival() { return shot.from().distanceToSqr(shot.to()) > 1.0e-8 ? 1 : 0; }
        boolean finale() { return shot.state() == State.FINAL_IMPACT; }
    }
    private record Frame(Flight flight, Vec3 anchor, double elapsed, double age, double travel, boolean detailed) {}

    private LindverDragonVolleyRenderer() {}

    @SubscribeEvent
    public static void receive(LindverDragonVolleyPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        var packet = event.packet;
        int owner = packet.owner();
        long now = level.getGameTime();
        switch (packet.cue()) {
            case CHARGE -> {
                Charge active = CHARGES.get(owner);
                if (active != null && active.cast() == packet.cast() && active.elapsed() > packet.charge()) return;
                if (!CHARGES.containsKey(owner) && CHARGES.size() >= MAX_CASTERS) CHARGES.pollFirstEntry();
                CHARGES.put(owner, new Charge(packet.cast(), packet.charge(), now));
            }
            case RELEASE -> {
                CHARGES.remove(owner);
                if (!FLASHES.containsKey(owner) && FLASHES.size() >= MAX_CASTERS) FLASHES.pollFirstEntry();
                FLASHES.put(owner, new Flash(packet.center(), packet.aim(), new AABB(packet.center(), packet.center()).inflate(2.6), now));
            }
            case FRAME -> applyFrame(packet, now);
            case ZONES -> {
                if (packet.zones().isEmpty()) {
                    ZONES.remove(owner);
                    return;
                }
                if (!ZONES.containsKey(owner) && ZONES.size() >= MAX_CASTERS) ZONES.pollFirstEntry();
                ZONES.put(owner, new ZoneFrame(now, temporalOffset(owner), packet.zones().stream().map(zone ->
                        new ZoneVisual(zone, new AABB(zone.center(), zone.center()).inflate(2.5, .3, 2.5))).toList()));
            }
            case CLEAR -> {
                CHARGES.remove(owner);
                FLASHES.remove(owner);
                FLIGHTS.entrySet().removeIf(entry -> entry.getKey().owner() == owner);
                ZONES.remove(owner);
            }
        }
    }

    private static void applyFrame(LindverDragonVolleyPacket packet, long now) {
        CHARGES.remove(packet.owner());
        int present = 0;
        for (Shot shot : packet.shots()) {
            present |= 1 << shot.slot();
            Key key = new Key(packet.owner(), packet.cast(), shot.slot());
            Flight previous = FLIGHTS.get(key);
            if (previous != null && (previous.shot().impact() || previous.shot().age() > shot.age())) continue;
            if (previous == null && FLIGHTS.size() >= MAX_HEADS) FLIGHTS.pollFirstEntry();
            AABB bounds = shot.impact() ? new AABB(shot.from(), shot.to()).inflate(3.0)
                    : new AABB(shot.from(), shot.to()).inflate(.85);
            bounds = bounds.expandTowards(shot.aim().scale(-Math.min(TAIL_LENGTH, shot.distanceAt(1))));
            FLIGHTS.put(key, new Flight(key, shot, bounds, now));
            if (shot.impact()) if (LindverRenderer.standalone(level, packet.owner())) {
                BossCombatVfx.impact(level, BossCombatVfx.owner(level, packet.owner()),
                    packet.cast() ^ (long) shot.slot() << 50, now + 1, shot.to(), shot.aim().reverse(), false,
                    shot.state() == State.FINAL_IMPACT ? 1.28 : .69,
                    shot.state() == State.FINAL_IMPACT ? 1.7 : 1.1, SharedVfx.Profile.SHADOW);
            }
        }
        int slots = present;
        FLIGHTS.values().removeIf(flight -> flight.key().owner() == packet.owner()
                && flight.key().cast() == packet.cast() && !flight.shot().impact()
                && (slots & 1 << flight.key().slot()) == 0);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        CHARGES.clear();
        FLIGHTS.clear();
        FLASHES.clear();
        ZONES.clear();
        level = current;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null) return;
        long now = level.getGameTime();
        CHARGES.values().removeIf(charge -> now - charge.received() > 10);
        FLIGHTS.values().removeIf(flight -> now - flight.received() > (flight.shot().impact() ? 19 : 3));
        FLASHES.values().removeIf(flash -> now - flash.received() > 8);
        ZONES.entrySet().removeIf(entry -> zoneElapsed(entry.getKey(), entry.getValue(), now) > 9
                || level.getEntity(entry.getKey()) instanceof LindverEntity boss && !boss.isAlive());
        if (now % 4 != 0 || mc.player == null) return;
        for (var entry : CHARGES.entrySet()) {
            if (!(level.getEntity(entry.getKey()) instanceof LindverEntity boss) || boss.isPhaseFiveShadow() || !charging(boss)
                    || boss.distanceToSqr(mc.player) > 32 * 32) continue;
            Vec3 chest = boss.position().add(0, boss.getBbHeight() * .65, 0);
            double angle = (entry.getValue().elapsed() + now - entry.getValue().received()) * .15;
            for (int i = 0; i < 2; i++) {
                Vec3 point = chest.add(Math.cos(angle + i * Math.PI) * 2.2, .48, Math.sin(angle + i * Math.PI) * 2.2);
                Vec3 inward = chest.subtract(point).scale(.055);
                level.addParticle(ParticleTypes.DRAGON_BREATH, point.x, point.y, point.z, inward.x, inward.y, inward.z);
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event) || level == null
                || level != Minecraft.getInstance().level
                || CHARGES.isEmpty() && FLIGHTS.isEmpty() && FLASHES.isEmpty() && ZONES.isEmpty())
            return;
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        var frames = collectFrames(event, camera, now);
        renderZones(event, camera, now);
        renderCharges(event, camera, now, partial);
        for (Flash flash : FLASHES.values()) {
            if (!event.getFrustum().isVisible(flash.bounds()) || flash.bounds().distanceToSqr(camera) > RANGE_SQUARED) continue;
            double age = Math.max(0, now - flash.received());
            SkillMeshes.surface(SkillMeshes.Asset.ORB_BURST, flash, flash.at(), flash.aim(),
                    1.1, 1.1, 1 - age / 8, age, SkillMeshes.Priority.BODY);
        }
        for (Frame frame : frames) {
            Flight flight = frame.flight();
            double scale = headScale(frame);
            if (scale <= .035) continue;
            var aim = flight.shot().aim();
            var head = frame.anchor();
            var rotation = new org.joml.Quaternionf().rotationTo(0, 0, 1, (float)aim.x, (float)aim.y, (float)aim.z);
            double distance = head.distanceTo(camera);
            SovereignAssetRenderer.submitRotated(SkillMeshes.Asset.DRAGON_SKULL, flight.key(), head, rotation,
                    scale, scale, scale, 1, SkillMeshes.Priority.CUE, distance);
            var hinge = head.add(new Vec3(rotation.transform(new org.joml.Vector3f(0, -.075f, -.19f))).scale(scale));
            rotation.rotateX((float)(.20 + .17 * Math.min(1, frame.age() / 2.8) + .075 * Math.sin(frame.age() * 1.25)));
            SovereignAssetRenderer.submitRotated(SkillMeshes.Asset.DRAGON_JAW, flight.key(), hinge, rotation,
                    scale, scale, scale, 1, SkillMeshes.Priority.BODY, distance);
            SkillMeshes.beam(SkillMeshes.Asset.ABSORPTION_FLOW, flight.key(),
                    head.subtract(aim.scale(Math.min(TAIL_LENGTH, frame.travel()))), head,
                    scale * .24, .8, frame.age(), SkillMeshes.Priority.BODY);
            if (frame.detailed()) PhotonSkillVfx.trail(level, flight.key(), head, 7, .22f, "textures/vfx/skills/trail_orb.png");
        }
        renderImpacts(frames);
    }

    private static long temporalOffset(int owner) {
        return level.getEntity(owner) instanceof LindverEntity boss ? boss.temporalOffset() : 0;
    }

    private static double zoneElapsed(int owner, ZoneFrame frame, double now) {
        return Math.max(0, now - frame.received() - Math.max(0, temporalOffset(owner) - frame.offset()));
    }

    private static void renderZones(RenderLevelStageEvent event, Vec3 camera, double now) {
        for (var entry : ZONES.entrySet()) {
            double elapsed = zoneElapsed(entry.getKey(), entry.getValue(), now);
            for (var visual : entry.getValue().visuals()) {
                double age = visual.zone().age() + elapsed;
                double distance = visual.bounds().distanceToSqr(camera);
                if (age > LindverDragonVolleySystem.BREATH_ZONE_TICKS + 1 || distance > RANGE_SQUARED
                        || !event.getFrustum().isVisible(visual.bounds())) continue;
                double fade = Math.clamp((LindverDragonVolleySystem.BREATH_ZONE_TICKS - age) / 10, 0, 1);
                double pulse = Math.exp(-(age % 10) * .3);
                SkillMeshes.model(SkillMeshes.Asset.CURSE_EDGE, visual, visual.zone().center().add(0, .045, 0),
                        SkillMeshes.FORWARD, 2.5, .45, 2.5, (.54 + .28 * pulse) * fade, age, SkillMeshes.Priority.CUE);
                SkillMeshes.ground(SkillMeshes.Asset.CURSE_SEAL, visual, visual.zone().center().add(0, .055, 0),
                        2.5, 2.5, .36 * fade, age, SkillMeshes.Priority.BODY);
            }
        }
    }

    private static List<Frame> collectFrames(RenderLevelStageEvent event, Vec3 camera, double now) {
        var frames = new ArrayList<Frame>(FLIGHTS.size());
        for (Flight flight : FLIGHTS.values()) {
            double distance = flight.bounds().distanceToSqr(camera);
            if (distance > RANGE_SQUARED || !event.getFrustum().isVisible(flight.bounds())) continue;
            double elapsed = Math.max(0, now - flight.received());
            Shot shot = flight.shot();
            double f = Math.min(elapsed, 1);
            // The interpolation never extrapolates past a checked endpoint, including wall hits.
            Vec3 anchor = shot.from().lerp(shot.to(), f);
            double travel = shot.distanceAt(f);
            frames.add(new Frame(flight, anchor, elapsed, shot.age() + f, travel, distance < 32 * 32));
        }
        return frames;
    }

    private static void renderCharges(RenderLevelStageEvent event, Vec3 camera, double now, float partial) {
        for (var entry : CHARGES.entrySet()) {
            if (!(level.getEntity(entry.getKey()) instanceof LindverEntity boss) || !charging(boss)) continue;
            Vec3 chest = boss.usesShenronCombatVisuals()
                    ? boss.getPosition(partial).add(0, boss.getEyeHeight(), 0)
                    : CastingSocketLayer.point(boss, com.bich.shenron.combat.CastingSockets.Socket.MOUTH, partial, null);
            if (chest == null) continue;
            double distance = chest.distanceToSqr(camera);
            if (distance > RANGE_SQUARED || !event.getFrustum().isVisible(boss.getBoundingBox().inflate(3.6))) continue;
            Charge charge = entry.getValue();
            double age = charge.elapsed() + Math.clamp(now - charge.received(), 0, 8);
            double pulse = Math.clamp(age / LindverDragonVolleySystem.CHARGE_TICKS, 0, 1);
            double gather = Math.clamp((age - 46) / 14, 0, 1);
            double radius = (2.54 - .77 * pulse * pulse) * (1 - gather * gather) + .06;
            double angle = age * .095 + age * pulse * .045;
            double birth = Math.min(1, age / 7);
            for (int i = 0; i < LindverDragonVolleySystem.VOLLEY_COUNT; i++) {
                double theta = angle + i * Math.TAU / LindverDragonVolleySystem.VOLLEY_COUNT;
                var pos = chest.add(Math.cos(theta) * radius, .19 * Math.sin(theta * 2 + age * .1), Math.sin(theta) * radius);
                var key = new Key(entry.getKey(), charge.cast(), i);
                double size = (.14 + pulse * .25) * birth;
                SkillMeshes.model(SkillMeshes.Asset.BEAM_CHARGE, key, pos, boss.getLookAngle(),
                        size, size, size, .86 * birth, age, SkillMeshes.Priority.BODY);
            }
        }
    }

    private static boolean charging(LindverEntity boss) {
        int cue = boss.getEarlySkillPose();
        return boss.isAlive() && (cue == LindverEarlySkillRules.POSE_DRAGON_CHARGE
                || cue == LindverEarlySkillRules.POSE_DRAGON_RELEASE);
    }

    private static double headScale(Frame frame) {
        // The native muzzle lanes are closer than a fully formed head. Grow as the slots fan apart.
        double grown = .36 + .64 * Math.clamp(frame.travel() / 4.7, 0, 1);
        if (!frame.flight().shot().impact()) return frame.elapsed() < 2.1 ? grown : 0;
        return grown * (1 - Math.clamp((frame.elapsed() - frame.flight().arrival()) / .65, 0, 1));
    }

    private static void renderImpacts(List<Frame> frames) {
        List<Flight> rings = new ArrayList<>(LindverDragonVolleySystem.VOLLEY_COUNT);
        for (int pass = 0; pass < 2; pass++) {
            boolean finale = pass == 0;
            for (Frame frame : frames) {
                Flight flight = frame.flight();
                Shot shot = flight.shot();
                if (!shot.impact() || flight.finale() != finale) continue;
                double time = frame.elapsed() - flight.arrival();
                if (time < 0) continue;
                boolean separate = true;
                for (Flight nearby : rings) {
                    if (nearby.key().owner() == flight.key().owner() && nearby.key().cast() == flight.key().cast()
                            && nearby.shot().to().distanceToSqr(shot.to()) < 1.65) {
                        separate = false;
                        break;
                    }
                }
                if (separate) rings.add(flight);
                Vec3 normal = shot.face() == null ? shot.aim().reverse() : Vec3.atLowerCornerOf(shot.face().getNormal());
                Vec3 at = shot.to().add(normal.scale(.022));
                if (!separate) continue;
                double radius = finale ? 2.5 : 1.28;
                SkillMeshes.surface(SkillMeshes.Asset.BARRAGE_IMPACT, flight.key(), at, normal, radius, radius,
                        1 - time / (finale ? 18 : 10), time, SkillMeshes.Priority.CUE);
            }
        }
    }
}
