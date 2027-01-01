package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.DivineSuppression;
import com.bich.shenron.combat.PunishmentPacket;
import com.bich.shenron.combat.PunishmentPacket.Beam;
import com.bich.shenron.combat.PunishmentPacket.Wave;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Bus.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Priority.*;
import static com.bich.shenron.combat.PunishmentTimeline.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class HeavenlyPunishmentRenderer {
    private record CastKey(int caster, long start) {}
    private record Part(CastKey cast, long pattern, int slot) {}
    private record Burst(CombatBursts.Cue cue, long expires) {}
    private record Decal(Vec3 at, double halfWidth, double halfDepth, SovereignAssetRenderer.TextureRegion uv) {}
    private record Surface(List<Decal> decals, long expires) {}
    private static final LinkedHashMap<CastKey, Scene> SCENES = new LinkedHashMap<>();
    private static final Quaternionf FLAT = new Quaternionf();
    private static ClientLevel world;
    private static boolean heardSuppression;

    private static final class Scene {
        final CastKey key;
        final PunishmentPacket snapshot;
        final Map<Integer, Wave> waves = new HashMap<>();
        final Map<Part, Burst> particles = new HashMap<>();
        final Map<Long, Surface> surfaces = new HashMap<>();
        final long owner;
        double heard = -1;
        long lastHit = Long.MIN_VALUE;
        Vec3 ground;
        boolean actorSeen;

        Scene(CastKey key, PunishmentPacket packet) {
            this.key = key;
            this.snapshot = packet;
            this.owner = Long.rotateLeft(key.start, 28) ^ key.caster ^ 0x6a7564676d656e74L;
        }

        Vec3 anchor() { return snapshot.anchor(); }
        Vec3 gate() { return anchor().add(0, 64, 0); }

        double age(double tick) {
            return time(tick - key.start, snapshot.charge(), snapshot.rain());
        }

        long end() { return key.start + snapshot.charge() + snapshot.rain(); }

        double density(double age) {
            return (.63 * fade(age, 0, 122) + .37 * fade(age, 242, 381)) * (1 - fade(age, 764, 811));
        }

        void stop() {
            particles.forEach((key, burst) -> VfxDirector.stopBurst(burst.cue, key));
            particles.clear();
            PhotonSkillVfx.stop(new Part(key, -1, 1));
            SpatialSoundController.cancel(owner);
        }
    }

    private HeavenlyPunishmentRenderer() {}

    @SubscribeEvent public static void receive(PunishmentPacket.Received event) {
        bind(Minecraft.getInstance().level);
        var packet = event.packet;
        var key = new CastKey(packet.caster(), packet.cast());
        if (packet.cancelled()) {
            var prior = SCENES.remove(key);
            if (prior != null) prior.stop();
            return;
        }
        if (world == null || world.getGameTime() >= packet.cast() + packet.charge() + packet.rain() + TAIL) return;
        if (!SCENES.containsKey(key) && SCENES.size() >= 8) {
            var oldest = SCENES.pollFirstEntry();
            if (oldest != null) oldest.getValue().stop();
        }
        var scene = SCENES.computeIfAbsent(key, ignored -> new Scene(key, packet));
        for (var wave : packet.waves()) if (world.getGameTime() - wave.impact() < TAIL) scene.waves.put(wave.id(), wave);
    }

    private static void bind(ClientLevel next) {
        if (world == next) return;
        clear();
        world = next;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) {
        clear();
        world = null;
    }

    private static void clear() {
        SCENES.values().forEach(Scene::stop);
        SCENES.clear();
        heardSuppression = false;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post ignored) {
        var mc = Minecraft.getInstance();
        bind(mc.level);
        if (world == null || mc.player == null || mc.isPaused() || SCENES.isEmpty()) return;
        long now = world.getGameTime();
        var iterator = SCENES.values().iterator();
        while (iterator.hasNext()) {
            var scene = iterator.next();
            var entity = world.getEntity(scene.key.caster);
            if (entity instanceof ShenronBossEntity boss && boss.punishmentActive()) scene.actorSeen = true;
            boolean cancelled = scene.actorSeen && now < scene.end() - 1 && entity instanceof ShenronBossEntity boss
                    && (!boss.isAlive() || !boss.punishmentActive());
            if (cancelled || now >= scene.end() + TAIL) {
                scene.stop();
                iterator.remove();
                continue;
            }
            scene.waves.values().removeIf(wave -> now - wave.impact() >= TAIL);
            scene.particles.values().removeIf(burst -> now >= burst.expires);
            scene.surfaces.values().removeIf(surface -> now >= surface.expires);
            double age = scene.age(now);
            if (scene.ground == null || now % 12 == 0) scene.ground = floor(mc, scene.anchor());
            var eye = mc.player.getEyePosition();
            if (eye.distanceToSqr(scene.anchor()) > 130 * 130) continue;
            if (age >= 8 && age < 775 && (now + scene.key.caster) % (CinematicMaterials.reduced() ? 24 : 12) == 0) {
                var at = eye.add(Math.cos(now * .39) * 8, -1.4, Math.sin(now * .39) * 8);
                burst(scene, new Part(scene.key, now, 7), CombatBursts.Cue.PUNISHMENT_ASH, now, at, scene.gate().subtract(at));
            }
            if (age >= 243 && age < 384 && entity instanceof ShenronBossEntity boss) {
                var heart = boss.position().add(0, boss.getBbHeight() * .76, 0);
                PhotonSkillVfx.trail(world, new Part(scene.key, -1, 1), heart.add(Math.cos(now * .23) * .69,
                                .35 + Math.sin(now * .19) * .45, Math.sin(now * .23) * .69), 9, .68f,
                        "textures/vfx/punishment/filament.png");
            }
            Beam nearest = nearestImpact(scene, eye, now, 3);
            if (nearest != null && (scene.lastHit == Long.MIN_VALUE || now - scene.lastHit >= 7)) {
                scene.lastHit = now;
                burst(scene, new Part(scene.key, nearest.seed(), 8), CombatBursts.Cue.PUNISHMENT_DUST,
                        now, nearest.foot().add(0, .3, 0), SkillMeshes.UP);
                if (!CinematicMaterials.reduced())
                    burst(scene, new Part(scene.key, nearest.seed(), 9), CombatBursts.Cue.PUNISHMENT_SPARK,
                            now, nearest.foot().add(0, .4, 0), SkillMeshes.UP);
            }
            int verdict = (int)Math.ceil(scene.snapshot.rain() * .916);
            long finale = scene.key.start + scene.snapshot.charge() + verdict;
            if (now == finale) {
                burst(scene, new Part(scene.key, now, 11), CombatBursts.Cue.PUNISHMENT_DUST,
                        now, scene.ground.add(0, .35, 0), SkillMeshes.UP);
            }
        }
    }

    private static void burst(Scene scene, Part key, CombatBursts.Cue cue, long now, Vec3 at, Vec3 direction) {
        if (CombatBursts.play(cue, key, now, at, direction)) scene.particles.put(key, new Burst(cue, now + 50));
    }

    private static Beam nearestImpact(Scene scene, Vec3 eye, long now, int period) {
        Beam best = null;
        double closest = 48 * 48;
        for (var wave : scene.waves.values()) {
            if (now < wave.impact() || now - wave.impact() >= period) continue;
            for (var beam : wave.beams()) {
                double distance = eye.distanceToSqr(beam.foot());
                if (distance < closest) {
                    best = beam;
                    closest = distance;
                }
            }
        }
        return best;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.opaque(event) || world == null || SCENES.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var eye = event.getCamera().getPosition();
        double now = world.getGameTime() + CinematicRenderPipeline.context().partialTick();
        for (var scene : SCENES.values()) {
            if (scene.anchor().distanceToSqr(eye) > 192 * 192) continue;
            double age = scene.age(now);
            // Warning meshes enter the shared batch before optional atmospheric layers.
            for (var wave : scene.waves.values()) renderWave(mc, scene, wave, now, eye, event);
            if (!CinematicMaterials.reduced() && !ShaderPackState.active()) {
                var nearest = nearestImpact(scene, eye, (long) now, 5);
                if (nearest != null && nearest.foot().distanceToSqr(eye) < 25 * 25)
                    FractureLens.skill(nearest.foot().add(0, 2.2, 0), 5.4, .22, now, false);
            }
            if (age < 0 || age >= 816) continue;
            gate(scene, eye, age);
            if (age < 241) descent(scene, eye, age);
            if (age > 247 && age < 398) judgment(scene, mc, eye, age);
            if (age > 720) verdict(scene, eye, age);
        }
    }

    private static void renderWave(Minecraft mc, Scene scene, Wave wave, double now, Vec3 eye, RenderLevelStageEvent event) {
        double time = now - wave.impact();
        if (time < -LEAD || time >= TAIL) return;
        for (var beam : wave.beams()) {
            var foot = beam.foot();
            if (eye.distanceToSqr(foot) > 132 * 132) continue;
            var bounds = beam.bounds(scene.anchor()).inflate(.24, .1, .24);
            if (!bounds.contains(eye) && event.getFrustum() != null && !event.getFrustum().isVisible(bounds)) continue;
            double height = scene.gate().y - foot.y;
            var ground = foot.add(0, .035, 0);
            long id = beam.seed();
            if (time < -STRIKE) {
                double red = fade(time, -LEAD + WARNING - 2, -STRIKE);
                warning(mc, scene, wave, beam, time < -LEAD + WARNING ? PUNISHMENT_SEAL : PUNISHMENT_CONDEMN,
                        eye, .82 + .17 * red);
                if (time >= -LEAD + WARNING) {
                    double charge = fade(time, -LEAD + WARNING, -STRIKE);
                    var origin = foot.add(0, height * (.88 - charge * .1), 0);
                    draw(PUNISHMENT_PLASMA, scene, id, 33, origin,
                            new Quaternionf().rotationY((float) time * .14f), .36 + 1.6 * charge,
                            height * (.04 + .19 * charge), .36 + 1.6 * charge, .82 * charge, time, eye, SkillMeshes.Priority.BODY);
                }
                if (eye.distanceToSqr(ground) < 26 * 26 && !CinematicMaterials.reduced()) {
                    var chip = ground.add(Math.cos(id) * 1.3, .16 + .66 * fade(time, -LEAD, -STRIKE), Math.sin(id) * 1.4);
                    draw(PUNISHMENT_DEBRIS, scene, id, 34, chip, new Quaternionf().rotationXYZ((float)time * .23f, .81f, .32f),
                            .25, .29, .25, .94, now, eye, SkillMeshes.Priority.BODY);
                }
            } else if (time < 0) {
                warning(mc, scene, wave, beam, PUNISHMENT_CONDEMN, eye, .82);
                double progress = Math.clamp((time + STRIKE + .25) / STRIKE, .06, 1);
                double flare = CinematicMaterials.reduced() ? .69 : 1;
                var origin = foot.add(0, height * (1 - progress), 0);
                var spin = new Quaternionf().rotationY((float) (id % 67 * .22 + time * .23));
                draw(PUNISHMENT_LANCE, scene, id, 35, origin, spin, 1.35, height * progress, 1.35, flare,
                        time, eye, SkillMeshes.Priority.CUE);
                draw(PUNISHMENT_PLASMA, scene, id, 36, origin, spin, 2.05, height * progress, 2.05,
                        flare * .75, time, eye, SkillMeshes.Priority.BODY);
                if (eye.distanceToSqr(foot) < 58 * 58)
                    draw(PUNISHMENT_BOLT, scene, id, 37, origin, spin, 3.3, height * progress, 3.3,
                            .69 * flare, time, eye, SkillMeshes.Priority.BODY);
            }
            if (time >= -2 && time < 8 && eye.distanceToSqr(foot) < 54 * 54 && !CinematicMaterials.reduced()) {
                double reach = fade(time, -3, 0);
                var smoke = foot.add(0, height * (1 - reach), 0);
                draw(PUNISHMENT_SMOKE, scene, id, 31, smoke, new Quaternionf().rotationY(id % 62 - (float)time * .29f),
                        2.9, height * reach, 2.9, .54 * (1 - fade(time, 1, 8)), time, eye, SkillMeshes.Priority.BODY);
            }
            if (time >= 0) {
                if (time < 3) draw(PUNISHMENT_PLASMA, scene, id, 36, ground,
                        new Quaternionf().rotationY((float)(id % 59 + time * .26)), 1.58, height * (1 - .21 * time),
                        1.58, .57 * (1 - fade(time, 0, 3)), time, eye, SkillMeshes.Priority.BODY);
                double residue = 1 - fade(time, 4, TAIL);
                draw(PUNISHMENT_FAULT, scene, id, 38, ground, FLAT, 2, 1, 2, residue, time, eye, SkillMeshes.Priority.BODY);
                if (time < 12 && eye.distanceToSqr(foot) < 41 * 41) {
                    double spread = 1.25 + 3.2 * fade(time, 0, 12);
                    draw(PUNISHMENT_WAKE, scene, id, 39, ground, new Quaternionf().rotationY(id % 51),
                            spread, .89, spread, residue * (1 - time / 12) * .63, time, eye, SkillMeshes.Priority.BODY);
                    var skitter = ground.add(Math.cos(id) * time * .24, .12 + Math.sin(time * .25) * .41, Math.sin(id) * time * .24);
                    draw(PUNISHMENT_DEBRIS, scene, id, 40, skitter,
                            new Quaternionf().rotationXYZ((float) time * .49f, id % 41, -.8f),
                            .33, .47, .34, .76 * residue, time, eye, SkillMeshes.Priority.BODY);
                }
            }
        }
    }

    private static void warning(Minecraft mc, Scene scene, Wave wave, Beam beam, SkillMeshes.Asset asset,
                                Vec3 eye, double opacity) {
        var center = beam.foot();
        if (center.distanceToSqr(eye) <= 24 * 24) {
            var surface = scene.surfaces.computeIfAbsent(beam.seed(),
                    ignored -> terrain(mc, center, wave.impact() + 3));
            if (!surface.decals.isEmpty()) {
                int slot = 150;
                for (var patch : surface.decals) {
                    SovereignAssetRenderer.groundDecal(asset, new Part(scene.key, beam.seed(), slot++),
                            patch.at, patch.halfWidth, patch.halfDepth, opacity, SkillMeshes.Priority.TELEGRAPH,
                            eye.distanceTo(patch.at), patch.uv);
                }
                return;
            }
        }
        draw(asset, scene, beam.seed(), 32, center.add(0, .035, 0), FLAT,
                2, 1, 2, opacity, 0, eye, SkillMeshes.Priority.TELEGRAPH);
    }

    private static Surface terrain(Minecraft mc, Vec3 center, long expires) {
        double minX = center.x - 2, minZ = center.z - 2, maxX = center.x + 2, maxZ = center.z + 2;
        var patches = new ArrayList<Decal>();
        boolean stepped = false;
        for (int x = net.minecraft.util.Mth.floor(minX); x < Math.ceil(maxX); x++) {
            for (int z = net.minecraft.util.Mth.floor(minZ); z < Math.ceil(maxZ); z++) {
                double x0 = Math.max(minX, x), z0 = Math.max(minZ, z);
                double x1 = Math.min(maxX, x + 1), z1 = Math.min(maxZ, z + 1);
                var sample = new Vec3((x0 + x1) * .5, center.y, (z0 + z1) * .5);
                if (!ChunkAvailability.hasChunk(mc.level, net.minecraft.core.BlockPos.containing(sample))) continue;
                var hit = mc.level.clip(new ClipContext(sample.add(0, 5, 0), sample.add(0, -5, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
                double y = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().y : center.y;
                stepped |= Math.abs(y - center.y) > .045;
                var uv = new SovereignAssetRenderer.TextureRegion((float)((x0 - minX) * .25),
                        (float)((z0 - minZ) * .25), (float)((x1 - x0) * .25), (float)((z1 - z0) * .25));
                patches.add(new Decal(new Vec3(sample.x, y + .038, sample.z), (x1 - x0) * .5, (z1 - z0) * .5, uv));
            }
        }
        return new Surface(stepped ? List.copyOf(patches) : List.of(), expires);
    }

    private static void gate(Scene scene, Vec3 eye, double age) {
        var at = scene.gate();
        double aperture = fade(age, 100, 206);
        double breakup = fade(age, 738, 800);
        double opacity = aperture * (1 - breakup);
        double size = 54 + 9 * aperture;
        double slow = 1 - .93 * fade(age, 375, 391) * (1 - fade(age, 399, 407));
        double clock = age > 374 && age < 407 ? 374 + (age - 374) * (.16 + .84 * slow) : age;
        draw(PUNISHMENT_STORM, scene, -1, 41, at.add(0, 7.5, 0), new Quaternionf().rotationY((float) clock * .009f),
                85, 22, 85, scene.density(age) * .79, clock, eye, SkillMeshes.Priority.CUE);
        if (!CinematicMaterials.reduced())
            draw(PUNISHMENT_STORM, scene, -1, 42, at.add(0, -3, 0), new Quaternionf().rotationY((float) clock * -.013f + 1.4f),
                    76, 16, 76, scene.density(age) * .57, clock * .65, eye, SkillMeshes.Priority.BODY);
        if (opacity < .015) return;
        draw(PUNISHMENT_GATE, scene, -1, 43, at, new Quaternionf().rotationY((float)clock * .005f),
                size, 46, size, opacity, clock * .74, eye, SkillMeshes.Priority.CUE);
        draw(PUNISHMENT_VAULT, scene, -1, 44, at.add(0, -4.4, 0), new Quaternionf().rotationY((float)clock * -.008f),
                size * .86, 34, size * .86, opacity * .91, clock, eye, SkillMeshes.Priority.CUE);

        var orientation = new Quaternionf().rotationX((float)(Math.PI * .5 - .18));
        var eyeCenter = at.add(0, -5.0, 0);
        double opening = fade(age, 240, 320);
        double focus = fade(age, 314, 370);
        double iris = Math.max(.50, 1 - .50 * fade(age, 382, 396) + .43 * fade(age, 403, 428));
        var look = eye.subtract(eyeCenter);
        double shiftX = (.30 * Math.sin(clock * .045) + Math.clamp(look.x * .041, -2.1, 2.1) * focus) * opening;
        double shiftZ = Math.clamp(look.z * .043, -2.1, 2.1) * focus * opening;
        draw(PUNISHMENT_SCLERA, scene, -1, 45, eyeCenter, orientation, 27, 24, 19, opacity, clock * .35, eye, SkillMeshes.Priority.CUE);
        draw(PUNISHMENT_IRIS, scene, -1, 46, eyeCenter.add(shiftX, -.65 - 1.8 * (1 - iris), shiftZ),
                orientation, 21 * iris, 18 * iris, 23, opacity * opening, clock * .7, eye, SkillMeshes.Priority.CUE);
        double lift = 8.8 * opening;
        draw(PUNISHMENT_LID_UPPER, scene, -1, 47, eyeCenter.add(0, .34, lift), orientation, 27.4, 24,
                19.6, opacity, clock, eye, SkillMeshes.Priority.CUE);
        draw(PUNISHMENT_LID_LOWER, scene, -1, 48, eyeCenter.add(0, .34, -lift*.89), orientation, 27.4, 24,
                19.6, opacity, clock + 2, eye, SkillMeshes.Priority.CUE);
        int cadence = CinematicMaterials.reduced() ? 58 : 27;
        double flash = clock % cadence;
        if (flash < 5 && age > 132 && age < 378) {
            double angle = Math.floor(clock / cadence) * 2.39996;
            var from = at.add(33 * Math.cos(angle), -22, 33 * Math.sin(angle));
            draw(PUNISHMENT_BOLT, scene, -1, 49, from, new Quaternionf().rotationY((float)angle),
                    18, 24, 18, .55 * (1 - flash / 5), clock, eye, SkillMeshes.Priority.BODY);
        }
    }

    private static void descent(Scene scene, Vec3 eye, double age) {
        if (eye.distanceToSqr(scene.anchor()) > 76 * 76) return;
        double glow = fade(age, 10, 74) * (1 - fade(age, 148, 233));
        var at = (scene.ground == null ? scene.anchor() : scene.ground);
        draw(PUNISHMENT_FAULT, scene, -1, 51, at, FLAT, 8.3, 1, 8.3, glow * .67, age, eye, SkillMeshes.Priority.BODY);
        int count = CinematicMaterials.reduced() ? 4 : 10;
        for (int i = 0; i < count; i++) {
            double angle = i * 2.39996 + age * (.012 + .0013 * i);
            double lift = ((age * (.44 + i * .027) + i * 7) % 67) / 67;
            double radius = (7.3 + i * 1.46) * (1 - lift * .63);
            var shard = at.add(radius * Math.cos(angle), 3 + 32 * lift, radius * Math.sin(angle));
            draw(PUNISHMENT_DEBRIS, scene, -1, 54 + i, shard, new Quaternionf().rotationXYZ((float)angle, i, (float)lift * 7),
                    .5 + i * .061, 1.2 + i * .071, .66, glow * fade(lift, 0, .24) * (1 - fade(lift, .72, 1)),
                    age, eye, SkillMeshes.Priority.BODY);
        }
    }

    private static void judgment(Scene scene, Minecraft mc, Vec3 eye, double age) {
        if (mc.level.getEntity(scene.key.caster) instanceof ShenronBossEntity boss) {
            var aura = boss.position().add(0, 1.2 + .4 * Math.sin(age * .071), 0);
            draw(PUNISHMENT_STORM, scene, -1, 66, aura, new Quaternionf().rotationY((float)age * .029f),
                    3.9, 2.4, 3.9, (.43 + .15 * Math.sin(age * .17)) * (1 - fade(age, 377, 398)), age,
                    eye, SkillMeshes.Priority.BODY);
            var heart = boss.position().add(0, boss.getBbHeight() * .74, 0);
            var beam = scene.gate().subtract(heart);
            var align = new Quaternionf().rotationTo(0, 1, 0, (float)beam.normalize().x, (float)beam.normalize().y, (float)beam.normalize().z);
            double opacity = fade(age, 247, 284) * (1 - fade(age, 383, 399));
            draw(PUNISHMENT_CONDUIT, scene, -1, 67, heart, align, .91, beam.length(), .91, .59 * opacity,
                    age, eye, SkillMeshes.Priority.BODY);
        }
        if (age < 318) return;
        for (var player : mc.level.players()) {
            if (player.isSpectator() || player.isCreative() || player == mc.player && mc.options.getCameraType().isFirstPerson()
                    || player.distanceToSqr(eye) > 30 * 30 || player.distanceToSqr(scene.anchor()) > scene.snapshot.radius() * scene.snapshot.radius()) continue;
            var face = new Quaternionf().rotationY((float) Math.toRadians(180 - player.yBodyRot))
                    .rotateX((float) Math.PI * .5f);
            var target = player.position().add(0, player.getBbHeight() * .59, 0)
                    .subtract(player.getLookAngle().multiply(.44, 0, .44));
            draw(PUNISHMENT_CONDEMN, scene, player.getId(), 68, target, face, .76, 1, .76,
                    .76 * fade(age, 318, 332) * (1 - fade(age, 381, 399)), age, eye, SkillMeshes.Priority.BODY);
        }
    }

    private static void verdict(Scene scene, Vec3 eye, double age) {
        var ground = scene.ground == null ? scene.anchor() : scene.ground;
        double ignition = fade(age, 722, 761);
        double fall = fade(age, 760, 767);
        double tail = 1 - fade(age, 769, 790);
        double height = Math.max(1, scene.gate().y - ground.y);
        draw(PUNISHMENT_IRIS_VERDICT, scene, -2, 81, scene.gate().add(0, -9.8, 0),
                new Quaternionf().rotationX((float)Math.PI * .5f), 15 * ignition, 15 * ignition, 7,
                ignition * (1 - fade(age, 766, 777)), age, eye, SkillMeshes.Priority.CUE);
        if (age >= 760 && age < 790) {
            var origin = ground.add(0, height * (1 - fall), 0);
            var twist = new Quaternionf().rotationY((float)age * .084f);
            draw(PUNISHMENT_LANCE, scene, -2, 82, origin, twist, 6.7, height * fall, 6.7,
                    tail * (CinematicMaterials.reduced() ? .47 : .93), age, eye, SkillMeshes.Priority.CUE);
            draw(PUNISHMENT_PLASMA, scene, -2, 83, origin, twist, 10.4, height * fall, 10.4,
                    .81 * tail, age, eye, SkillMeshes.Priority.CUE);
        }
        if (age >= 767) {
            double spread = 3.5 + 55 * fade(age, 767, 800);
            draw(PUNISHMENT_WAKE, scene, -2, 84, ground, new Quaternionf().rotationY(.31f),
                    spread, 5.0, spread, .76 * (1 - fade(age, 771, 805)), age, eye, SkillMeshes.Priority.CUE);
            for (int i = 0, count = CinematicMaterials.reduced() ? 5 : 14; i < count; i++) {
                double theta = i * 2.39996;
                double elapsed = (age - 767) * (.69 + i % 5 * .11);
                var piece = scene.gate().add(Math.cos(theta) * (28 + elapsed), 2 + .55 * elapsed - .028 * elapsed * elapsed,
                        Math.sin(theta) * (28 + elapsed));
                draw(PUNISHMENT_DEBRIS, scene, -2, 86 + i, piece,
                        new Quaternionf().rotationXYZ((float) elapsed * .17f, (float)theta, (float)age*.06f),
                        2.5 + i % 4, 5.1, 2.8, 1 - fade(age, 783, 813), age, eye, SkillMeshes.Priority.BODY);
            }
        }
    }

    private static Vec3 floor(Minecraft mc, Vec3 anchor) {
        if (!ChunkAvailability.hasChunk(mc.level, net.minecraft.core.BlockPos.containing(anchor))) return anchor;
        var hit = mc.level.clip(new ClipContext(anchor.add(0, 3, 0), anchor.add(0, -12, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0, .035, 0) : anchor;
    }

    private static void draw(SkillMeshes.Asset asset, Scene scene, long id, int slot, Vec3 at, Quaternionf rotation,
                             double x, double y, double z, double alpha, double time, Vec3 eye, SkillMeshes.Priority priority) {
        if (alpha < .01 || x < .001 || y < .001 || z < .001) return;
        SovereignAssetRenderer.submitRotated(asset, new Part(scene.key, id, slot), at, rotation, x, y, z,
                alpha, time, priority, at.distanceTo(eye));
    }

    public static double exposure(Vec3 eye, float partial) {
        if (world == null || world != Minecraft.getInstance().level) return 0;
        double now = world.getGameTime() + partial, value = 0;
        for (var scene : SCENES.values()) {
            var diff = eye.subtract(scene.anchor());
            double edge = Math.max(Math.abs(diff.x), Math.abs(diff.z));
            value = Math.max(value, scene.density(scene.age(now))
                    * (1 - fade(edge, scene.snapshot.radius() * .83, scene.snapshot.radius() + 25)));
        }
        return value;
    }

    public static double finalImpulse(Vec3 eye, float partial) {
        if (world == null || world != Minecraft.getInstance().level) return 0;
        double now = world.getGameTime() + partial, value = 0;
        for (var scene : SCENES.values()) {
            double age = scene.age(now);
            double strike = fade(age, 763, 768) * (1 - fade(age, 769, 797));
            double pulse = fade(age, 321, 323) * (1 - fade(age, 325, 337))
                    + fade(age, 394, 397) * (1 - fade(age, 402, 414));
            value = Math.max(value, (.35 * pulse + strike) * (1 - fade(eye.distanceTo(scene.anchor()), 8, 90)));
        }
        return value;
    }

    static void audio(ClientLevel level) {
        var mc = Minecraft.getInstance();
        if (level != world || mc.player == null) return;
        var eye = mc.player.getEyePosition();
        long now = level.getGameTime();
        for (var scene : SCENES.values()) {
            double age = scene.age(now);
            double previous = scene.heard;
            scene.heard = age;
            if (eye.distanceToSqr(scene.anchor()) > 142 * 142) continue;
            if (previous < 0 && age > 15) previous = age;
            double silence = fade(age, 375, 388) * (1 - fade(age, 400, 407));
            if (silence > 0) SpatialSoundController.duck(COMBAT, 1 - .7 * silence);
            if (age < 402)
                SpatialSoundController.loop(scene.owner, "gateway.gravity", scene.anchor(), (.16 + .45 * fade(age, 80, 375))
                        * (1 - silence) * fade(age, 0, 20), .64 + .27 * fade(age, 100, 374), 126, COMBAT, MOVING);
            if (age >= 402 && age < 765)
                SpatialSoundController.loop(scene.owner, "gateway.wind", scene.anchor(), .21 * (1 - fade(age, 722, 765)),
                        .75, 106, COMBAT, AMBIENCE);
            beat(scene, previous, age, 20, "gateway.crack", scene.anchor(), .49, .68);
            beat(scene, previous, age, 100, "gateway.unfold", scene.gate(), .85, .67);
            beat(scene, previous, age, 241, "gateway.singularity", scene.gate(), .79, .84);
            beat(scene, previous, age, 320, "relic.socket_lock", eye, .41, .82);
            beat(scene, previous, age, 767, "gateway.divine_strike", scene.anchor(), .93, .76);
            beat(scene, previous, age, 780, "gateway.collapse", scene.gate(), .75, .70);
            if (now % 9 == 0) {
                var point = nearestImpact(scene, eye, now, 5);
                if (point != null) SpatialSoundController.one(scene.owner, "gateway.pad_impact", point.foot(), .52, .85,
                        79, COMBAT, INTERACTION, 9);
            }
        }
        int hit = DivineSuppression.age(mc.player);
        if (hit < 0) heardSuppression = false;
        else {
            if (hit <= 3 && !heardSuppression)
                SpatialSoundController.one(mc.player.getId(), "relic.eternity.chime", eye, .44, .78, 14, COMBAT, IMPACT, 25);
            heardSuppression = true;
            SpatialSoundController.duck(COMBAT, .56 + .44 * fade(hit, 3, 22));
        }
    }

    private static void beat(Scene scene, double previous, double age, int mark, String sound, Vec3 at, double volume, double pitch) {
        if (previous < mark && age >= mark)
            SpatialSoundController.one(scene.owner, sound, at, volume, pitch, 161, COMBAT, IMPACT, 18);
    }
}
