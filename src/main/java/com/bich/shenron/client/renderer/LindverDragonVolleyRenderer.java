package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverDragonVolleyPacket;
import com.bich.shenron.combat.LindverDragonVolleyPacket.Shot;
import com.bich.shenron.combat.LindverDragonVolleyPacket.State;
import com.bich.shenron.combat.LindverDragonVolleySystem;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverDragonVolleyRenderer {
    private static final double RANGE_SQUARED = LindverDragonVolleyPacket.VIEW_DISTANCE * LindverDragonVolleyPacket.VIEW_DISTANCE;
    private static final double TAIL_LENGTH = 7.0;
    private static final int MAX_HEADS = 96, MAX_CASTERS = 16;
    private static final int VIOLET = 0x9143d9, LILAC = 0xe7caff, DARK = 0x241036;
    private static final LinkedHashMap<Key, Flight> FLIGHTS = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, Charge> CHARGES = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, Flash> FLASHES = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, ZoneFrame> ZONES = new LinkedHashMap<>();
    private static final Vec3 ZONE_NW = new Vec3(-2.5, 0, -2.5), ZONE_NE = new Vec3(2.5, 0, -2.5);
    private static final Vec3 ZONE_SW = new Vec3(-2.5, 0, 2.5), ZONE_SE = new Vec3(2.5, 0, 2.5);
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
        if (!CinematicRenderPipeline.translucent(event) || level == null
                || level != Minecraft.getInstance().level
                || CHARGES.isEmpty() && FLIGHTS.isEmpty() && FLASHES.isEmpty() && ZONES.isEmpty())
            return;
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        var frames = collectFrames(event, camera, now);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var pose = new PoseStack();
        pose.mulPose(event.getModelViewMatrix());
        if (!frames.isEmpty()) {
            var solid = buffers.getBuffer(LindverDragonVolleyMesh.CARAPACE);
            for (Frame frame : frames) {
                double scale = headScale(frame);
                if (scale <= .035) continue;
                pose.pushPose();
                orient(pose, frame.anchor().subtract(camera), frame.flight().shot().aim());
                pose.scale((float) scale, (float) scale, (float) scale);
                LindverDragonVolleyMesh.head(solid, pose, frame.age(), 1);
                pose.popPose();
            }
            buffers.endBatch(LindverDragonVolleyMesh.CARAPACE);
        }

        var glow = buffers.getBuffer(SILVER);
        renderZones(event, glow, pose, camera, now);
        renderCharges(event, glow, pose, camera, now, partial);
        for (Flash flash : FLASHES.values()) {
            if (!event.getFrustum().isVisible(flash.bounds()) || flash.bounds().distanceToSqr(camera) > RANGE_SQUARED) continue;
            pose.pushPose();
            orient(pose, flash.at().subtract(camera), flash.aim());
            LindverDragonVolleyMesh.discharge(glow, pose, Math.max(0, now - flash.received()),
                    flash.at().distanceToSqr(camera) < 32 * 32);
            pose.popPose();
        }
        for (Frame frame : frames) renderFlight(glow, pose, camera, frame);
        renderImpacts(glow, pose, camera, frames);
        buffers.endBatch(SILVER);
    }

    private static long temporalOffset(int owner) {
        return level.getEntity(owner) instanceof LindverEntity boss ? boss.temporalOffset() : 0;
    }

    private static double zoneElapsed(int owner, ZoneFrame frame, double now) {
        return Math.max(0, now - frame.received() - Math.max(0, temporalOffset(owner) - frame.offset()));
    }

    private static void renderZones(RenderLevelStageEvent event, VertexConsumer out, PoseStack pose, Vec3 camera, double now) {
        for (var entry : ZONES.entrySet()) {
            double elapsed = zoneElapsed(entry.getKey(), entry.getValue(), now);
            for (var visual : entry.getValue().visuals()) {
                double age = visual.zone().age() + elapsed;
                double distance = visual.bounds().distanceToSqr(camera);
                if (age > LindverDragonVolleySystem.BREATH_ZONE_TICKS + 1 || distance > RANGE_SQUARED
                        || !event.getFrustum().isVisible(visual.bounds())) continue;
                double fade = Math.clamp((LindverDragonVolleySystem.BREATH_ZONE_TICKS - age) / 10, 0, 1);
                double pulse = Math.exp(-(age % 10) * .3);
                pose.pushPose();
                Vec3 center = visual.zone().center();
                pose.translate(center.x - camera.x, center.y - camera.y + .045, center.z - camera.z);
                int fog = color((.12 + .1 * pulse) * fade, DARK);
                tri(out, pose, ZONE_NW, ZONE_SW, ZONE_NE, fog);
                tri(out, pose, ZONE_NE, ZONE_SW, ZONE_SE, fog);
                int edge = color(.42 + .28 * pulse + .12 * fade, LILAC);
                line(out, pose, ZONE_NW, ZONE_NE, .037, edge);
                line(out, pose, ZONE_NE, ZONE_SE, .037, edge);
                line(out, pose, ZONE_SE, ZONE_SW, .037, edge);
                line(out, pose, ZONE_SW, ZONE_NW, .037, edge);
                if (distance < 32 * 32 && fade > .01) {
                    int crack = color((.25 + .42 * pulse) * fade, VIOLET);
                    bolt(out, pose, ZONE_NW.scale(.74), ZONE_SE.scale(.74), 7, .021, crack);
                    bolt(out, pose, Vec3.ZERO, ZONE_NE.scale(.65), 13, .018, crack);
                    bolt(out, pose, Vec3.ZERO, ZONE_SW.scale(.65), 23, .018, crack);
                }
                pose.popPose();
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

    private static void renderCharges(RenderLevelStageEvent event, VertexConsumer out, PoseStack pose,
                                      Vec3 camera, double now, float partial) {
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
            pose.pushPose();
            Vec3 pos = chest.subtract(camera);
            pose.translate(pos.x, pos.y, pos.z);
            pose.mulPose(Axis.ZP.rotation(.34F));
            pose.mulPose(Axis.XP.rotation(-.27F));
            ring(out, pose, radius, .044, 32, angle, color(birth * .72, DARK));
            ring(out, pose, radius + .08, .014, 32, -angle, color(birth * .56, VIOLET));
            for (int i = 0; i < LindverDragonVolleySystem.VOLLEY_COUNT; i++) {
                double theta = angle + i * Math.TAU / LindverDragonVolleySystem.VOLLEY_COUNT;
                double h = .19 * Math.sin(theta * 2 + age * .1);
                double x = Math.cos(theta) * radius, z = Math.sin(theta) * radius;
                pose.pushPose();
                pose.translate(x, h, z);
                pose.mulPose(Axis.YP.rotation((float) (age * .21 + theta)));
                pose.mulPose(Axis.XP.rotation((float) theta));
                LindverDragonVolleyMesh.orb(out, pose, (.54 + pulse * .89) * birth,
                        birth * (.87 + .12 * Math.sin(age * .37 + i)));
                pose.popPose();
                if (distance < 31 * 31 && i % 2 == 0 && age > 8) {
                    // Faint dragon forms follow the orbit behind the motes.
                    pose.pushPose();
                    pose.translate(Math.cos(theta - .35) * radius, h + .29, Math.sin(theta - .35) * radius);
                    pose.mulPose(Axis.YP.rotation((float) (-theta + .35)));
                    pose.scale(1.34F, 1.34F, 1.34F);
                    LindverDragonVolleyMesh.head(out, pose, age * .4, birth * (.28 + pulse * .26));
                    pose.popPose();
                    boundedBolt(out, pose, new Vec3(x, h, z), new Vec3(0, .28, 0),
                            i * 25L + (int) (age * .36), 5, .016, .22, color(birth * (.27 + pulse * .29), LILAC));
                }
            }
            pose.popPose();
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

    private static void renderFlight(VertexConsumer out, PoseStack pose, Vec3 camera, Frame frame) {
        double scale = headScale(frame);
        if (scale <= .035) return;
        Flight flight = frame.flight();
        pose.pushPose();
        orient(pose, frame.anchor().subtract(camera), flight.shot().aim());
        double length = Math.min(TAIL_LENGTH, frame.travel());
        double energy = Math.min(1, scale * 1.5) * (1 - Math.clamp((frame.elapsed() - 1.15) * .58, 0, .8));
        LindverDragonVolleyMesh.tail(pose, length, frame.age() + flight.key().slot() * .73,
                energy, frame.detailed());
        pose.pushPose();
        pose.scale((float) scale, (float) scale, (float) scale);
        LindverDragonVolleyMesh.mouth(out, pose, frame.age(), energy);
        pose.popPose();
        if (frame.detailed() && length > 2.6) {
            pose.translate(0, 0, -1.24);
            pose.scale(.82F, .82F, .82F);
            LindverDragonVolleyMesh.head(out, pose, frame.age() - .4, energy * .19);
        }
        pose.popPose();
    }

    private static void renderImpacts(VertexConsumer out, PoseStack pose, Vec3 camera, List<Frame> frames) {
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
                pose.pushPose();
                orient(pose, at.subtract(camera), normal);
                LindverDragonVolleyMesh.burst(out, pose, time, flight.key().cast() * 17 + shot.slot(),
                        finale, frame.detailed(), separate);
                pose.popPose();
            }
        }
    }

    private static void orient(PoseStack pose, Vec3 at, Vec3 aim) {
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(aim.x, aim.z)));
        pose.mulPose(Axis.XP.rotation((float) -Math.atan2(aim.y, aim.horizontalDistance())));
    }
}
