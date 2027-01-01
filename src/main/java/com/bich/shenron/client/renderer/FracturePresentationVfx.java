package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.GatewayRitualTimeline;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Owns Photon leases driven by the fracture, guardian and gateway snapshots. */
final class FracturePresentationVfx {
    private static final long GATEWAY = 0x4741544557415900L;
    private static final long FORMATION = 0x52454c4943000000L;
    private static final Set<VfxDirector.Key> active = new HashSet<>();
    private static final Set<VfxDirector.Key> seen = new HashSet<>();

    static void tick(ClientLevel level) {
        var mc = Minecraft.getInstance();
        var gateway = UnknownGatewayPacket.client(level);
        long now = level.getGameTime();
        if (gateway != null) {
            long offset = now - gateway.receivedAt();
            portal(level, gateway.packet().scene(), offset);
            portal(level, gateway.packet().existing(), offset);
        }
        if (mc.player != null) {
            DomainClient.tick(mc);
            PhenomenonPresentation.tick(mc);
            RelicCinematics.photon(level);
            GuardianAwakeningVfx.photon(level);
            GuardianCombatVfx.tick(level);
        }
        for (var key : active) if (!seen.contains(key)) SharedVfx.stop(level, key, now, 0);
        active.clear();
        active.addAll(seen);
        seen.clear();
    }

    private static void portal(ClientLevel level, UnknownGatewayPacket.Scene scene, long offset) {
        if (scene == null || scene.paused() || !level.hasChunkAt(scene.base())) return;
        double age = scene.age(offset, 0);
        if (scene.stage() == UnknownGatewayPacket.Stage.PREVIEW) return;
        var focus = Vec3.atBottomCenterOf(scene.base());
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = camera.distanceTo(focus);
        if (distance > GatewayVfx.quality().distance) return;
        UUID owner = new UUID(GATEWAY, scene.base().asLong());
        if (scene.stage() == UnknownGatewayPacket.Stage.FAILED || scene.stage()==UnknownGatewayPacket.Stage.CANCELLED) {
            double failure = 1 - GatewayRitualTimeline.ease(age, 8, GatewayRitualTimeline.FAILURE);
            if (failure > .01)
                point(level, "gateway/shroud", owner, scene.seed(), 7, focus.add(0, 1.2, 0), 6, .55 * failure);
            return;
        }

        double spread = UnknownGatewayRenderer.aperture(scene, age);
        double dark = GatewayEnvironment.envelope(scene, age);
        var mouth = focus.add(0, scene.height()*.46, 0);
        if (dark > .01 && distance < 82) {
            point(level, "gateway/shroud", owner, scene.seed(), 0, focus.add(0, .12, 0),
                    scene.height()*1.37, dark * (GatewayVfx.reduced() ? .62 : .91));
        }
        if (scene.stage()==UnknownGatewayPacket.Stage.OPENING) {
            int hit=GatewayRitualTimeline.strike(scene.duration());
            if (age>=hit && age<hit+3) {
                var singularity=com.bich.shenron.world.fracture.TrinityOrbitSolver.singularity(scene);
                long tick=level.getGameTime()-(int)age+hit;
                GatewayVfx.burst(level,CombatBursts.Cue.GATEWAY_DEBRIS,scene,747,tick,singularity,SkillMeshes.UP);
                if (!GatewayVfx.reduced() && distance<35) {
                    var surface=GatewayVfx.ground(Minecraft.getInstance(),focus,1.2);
                    GatewayVfx.burst(level,GatewayVfx.terrain(level,surface),scene,748,tick,surface,SkillMeshes.UP);
                }
                once(level,"gateway/dissolving_edge",owner,scene.seed(),8,tick,singularity,
                        scene.height()*.21,GatewayVfx.reduced()?.48:.87);
            }
        }
        if (spread < .024) return;
        int transition = scene.stage() == UnknownGatewayPacket.Stage.OPENING
                ? GatewayRitualTimeline.at(scene.duration(), GatewayRitualTimeline.Phase.STABILIZATION) : 18;
        if ((scene.stage() == UnknownGatewayPacket.Stage.OPENING || scene.stage() == UnknownGatewayPacket.Stage.CLOSING)
                && age >= transition && age <= transition + 2)
            once(level, "gateway/dissolving_edge", owner, scene.seed(), 6,
                    level.getGameTime() - (long) age + transition, mouth, 3.2, .76);
        var normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
        double rim = 1.9*scene.heightScale();
        point(level, "gateway/aperture_flow", owner, scene.seed(), 1, mouth.add(normal.scale(.08)),
                .27 + spread * rim, spread * .51);
        if (distance < 49 && !GatewayVfx.reduced() && VfxDirector.decorationRoom()) {
            long now = level.getGameTime();
            double time = scene.stage() == UnknownGatewayPacket.Stage.OPENING || scene.stage() == UnknownGatewayPacket.Stage.CLOSING
                    ? age : now;
            for (int i = 0; i < (GatewayVfx.quality().arcs > 1 ? 3 : 1); i++) {
                double orbitTick = time + i * 13;
                double travel = (orbitTick % 39) / 39;
                double angle = time * .109 + i * Math.TAU / 3;
                double ring = (1.14 - .93 * travel) * spread * (4.4*scene.heightScale());
                var tangent = Vec3.atLowerCornerOf(scene.facing().getClockWise().getNormal());
                var at = mouth.add(tangent.scale(Math.cos(angle) * ring))
                        .add(normal.scale(Math.sin(angle) * ring * .68))
                        .add(0, (1 - travel) * Math.sin(angle * .79) * 2.1*scene.heightScale(), 0);
                point(level, "gateway/intake", owner, scene.seed() ^ (long) (orbitTick / 39), 2 + i, at, .21 + .12 * spread,
                        Math.sin(Math.PI * travel) * spread * .88);
            }
            if (now % 11 == 0) {
                int side = (now & 1) == 0 ? 1 : -1;
                var edge = GatewayLightningVfx.edge(scene, focus, .18 + .63 * GatewayLightningVfx.unit(now ^ scene.seed()), side, spread);
                GatewayVfx.burst(level, CombatBursts.Cue.GATEWAY_MIST, scene, 708, now, edge, mouth.subtract(edge));
            }
        }
    }

    static void formation(ClientLevel level, com.bich.shenron.world.fracture.FracturePacket.Scene scene, double age) {
        if (age < 0 || age >= FractureTimeline.CLAIM || !CovenantClientConfig.REALITY_EFFECTS.get()) return;
        UUID owner = new UUID(FORMATION, net.minecraft.core.BlockPos.containing(scene.relic()).asLong());
        long cast = level.getGameTime() - (long) age;
        // Scene coordinates remain stable across correction and late tracking.
        long sceneKey = net.minecraft.core.BlockPos.containing(scene.dragon()).asLong() ^ Double.doubleToLongBits(scene.yaw());
        double disperse = FractureTimeline.smooth(age, 8, 55) * (1 - FractureTimeline.smooth(age, 130, 224));
        double compress = FractureTimeline.smooth(age, 100, FractureTimeline.ASSEMBLY)
                * (1 - FractureTimeline.smooth(age, 364, FractureTimeline.CLAIM));
        var heart = scene.relic().add(EndFractureCinematic.heart(scene, age));
        if (compress > .015)
            point(level, "relic/silver_core", owner, sceneKey, 0, heart,
                    1.9 - 1.3 * FractureTimeline.smooth(age, FractureTimeline.ASSEMBLY, 419), .7 * compress);
        int count = VfxDirector.decorationRoom() && !CinematicMaterials.reduced() ? 4 : 2;
        for (int i = 0; i < count && disperse > .02; i++) {
            double orbit = i * Math.TAU / count + age * .027;
            double fraction = FractureTimeline.smooth(age, 15 + 9 * i, FractureTimeline.ASSEMBLY + 4 * i);
            var fragments = scene.dragon().add(Math.cos(orbit) * 8 * (1 - fraction), 2.4 + i,
                    Math.sin(orbit) * 8 * (1 - fraction)).lerp(heart, fraction);
            point(level, "relic/silver_wake", owner, sceneKey, 2 + i, fragments, .36, disperse * .82);
        }
        if (age >= FractureTimeline.ASSEMBLY && age <= FractureTimeline.ASSEMBLY + 2)
            once(level, "relic/silver_burst", owner, sceneKey, 8, cast + FractureTimeline.ASSEMBLY, heart, 1.45, 1);
        if (age >= 414 && age <= 416)
            once(level, "relic/silver_burst", owner, sceneKey, 9, cast + 414, scene.relic().add(0, .48, 0), .82, .9);
    }

    static String style(RelicEnergy energy) {
        return energy == null ? "relic/silver" : switch (energy) {
            case ABYSSAL -> "relic/abyssal";
            case DESTRUCTION -> "relic/destruction";
            case ETERNITY -> "relic/eternity";
        };
    }

    static void point(ClientLevel level, String preset, UUID owner, long cast, int lane, Vec3 at, double radius, double gain) {
        if (SharedVfx.finite(at)) lease(level, preset, owner, cast, lane, new VfxAttachment.World(at), null, radius, gain);
    }

    static void stream(ClientLevel level, String preset, UUID owner, long cast, int lane, Vec3 from, Vec3 to,
                       double radius, double gain) {
        if (!SharedVfx.finite(from) || !SharedVfx.finite(to) || from.distanceToSqr(to) < .001) return;
        lease(level, preset, owner, cast, lane, new VfxAttachment.World(from), new VfxAttachment.World(to), radius, gain);
    }

    static void lease(ClientLevel level, String preset, UUID owner, long cast, int lane, VfxAttachment from,
                      VfxAttachment to, double radius, double gain) {
        lease(level, preset, owner, cast, lane, from, to, radius, gain, false, null, -1);
    }

    static void lease(ClientLevel level, String preset, UUID owner, long cast, int lane, VfxAttachment from,
                      VfxAttachment to, double radius, double gain, boolean distortion, Integer rgb, long started) {
        if (gain <= .015 || radius <= .01) return;
        var key = CombatVfxReceipts.key(preset, owner, cast, lane);
        seen.add(key);
        var options = options(to, radius, gain, true, rgb).withDistortion(distortion);
        if (started < 0) SharedVfx.sustain(level, key, from, options);
        else VfxDirector.snapshot(level, key, level.getGameTime(), started, from, options);
    }

    static void once(ClientLevel level, String preset, UUID owner, long cast, int lane, long start,
                     Vec3 at, double radius, double gain) {
        if (!SharedVfx.finite(at) || start < 0 || gain <= .015) return;
        var key = CombatVfxReceipts.key(preset, owner, cast, lane);
        SharedVfx.update(level, key, start, start, SharedVfx.seed(key), new VfxAttachment.World(at),
                options(null, radius, gain, false, null));
    }

    private static SharedVfx.Options options(VfxAttachment to, double radius, double gain, boolean continuous, Integer rgb) {
        double intensity = Math.clamp(gain, 0, 1.6);
        return new SharedVfx.Options(to, null, continuous ? SharedVfx.Playback.CONTINUOUS : SharedVfx.Playback.ONCE,
                24, Math.max(1, radius / 32), 0, rgb, new SharedVfx.Envelope(intensity, intensity, intensity, SharedVfx.Easing.LINEAR),
                SharedVfx.Lod.AUTO, null, false, false, false).withRadius(Math.clamp(radius, .01, 32));
    }

    static void clear() {
        GuardianCombatVfx.clear();
        active.clear();
        seen.clear();
    }

    private FracturePresentationVfx() {}
}
