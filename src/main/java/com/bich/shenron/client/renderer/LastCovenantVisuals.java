package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronLifecycleVfxPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.CovenantPillars;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import com.bich.shenron.world.altar.ShenronMusicPacket.DeathScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.client.renderer.CovenantParticles.Departure.*;
import static com.bich.shenron.entity.ShenronDeathCinematic.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LastCovenantVisuals {
    private static final Quaternionf IDENTITY = new Quaternionf();
    private static final String[] LIMBS = {"right_foot", "left_foot", "left_hand", "right_hand", "chest", "head"};
    private static final Map<UUID, Actor> ACTORS = new HashMap<>();
    private static final Map<UUID, Scene> SCENES = new HashMap<>();
    private static final Map<ShenronLifecycleVfxPacket.Key, ShenronLifecycleVfxPacket> LEGACY_BEATS = new java.util.LinkedHashMap<>();
    private static ClientLevel world;
    private static long frame;

    private static final class Actor {
        final Map<String, Matrix4f> bones = new HashMap<>();
        Vec3 feet;
        float age;
        boolean sovereign, charging, landing;
        long frame;
    }

    private static final class Scene {
        float previous = Float.NaN;
        long seen;
        long start;
        Matrix4f grip;
        Vec3 coreOffset;
        Vec3 swordBreakAt;
    }

    private LastCovenantVisuals() {}

    public static void track(ShenronBossEntity boss, Vec3 feet, float age) {
        if (!CinematicRenderPipeline.mainView()) return;
        if (world != boss.level()) reset((ClientLevel) boss.level());
        var actor = ACTORS.computeIfAbsent(boss.getUUID(), ignored -> new Actor());
        actor.age = age;
        actor.feet = feet;
        actor.sovereign = boss.isLastCovenant();
        actor.charging = boss.isDeathCharging();
        actor.landing = boss.isDeathLanding();
        actor.frame = frame;
    }

    public static void bone(ClientLevel level, UUID owner, String name, Matrix4f matrix, float age) {
        if (!CinematicRenderPipeline.mainView()) return;
        var actor = world == level ? ACTORS.get(owner) : null;
        if (actor != null) actor.bones.put(name, matrix);
    }

    public static DeathScene snapshot(ShenronBossEntity boss) {
        var received = ShenronMusicPacket.lastCovenant(boss.level());
        return received != null && received.packet().bossId().equals(boss.getUUID())
                ? received.packet().deathScene() : null;
    }

    @SubscribeEvent public static void frame(RenderFrameEvent.Pre event) { frame = CinematicRenderPipeline.frameId(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    private static void reset(ClientLevel next) {
        CovenantParticles.clear(next);
        ACTORS.clear();
        SCENES.clear();
        LEGACY_BEATS.clear();
        world = next;
    }

    @EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
    public static final class Reload {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) resources -> {
                ACTORS.clear();
                CovenantParticles.clear(null);
            });
        }
    }

    @SubscribeEvent public static void beat(ShenronLifecycleVfxPacket.Received event) {
        var packet = event.packet;
        if (packet.beat() != ShenronLifecycleVfxPacket.Beat.DEATH_LANDING
                && packet.beat() != ShenronLifecycleVfxPacket.Beat.REWARD) return;
        var level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location())
                || !packet.liveAt(level.getGameTime())) return;
        if (world != level) reset(level);
        if (LEGACY_BEATS.size() < 40) LEGACY_BEATS.putIfAbsent(packet.key(), packet);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (world != level) reset(level);
        CovenantParticles.tick(level);
        if (level == null) return;
        long time = level.getGameTime();
        LEGACY_BEATS.values().removeIf(packet -> !packet.liveAt(time));
        var live = ShenronMusicPacket.lastCovenant(level);
        var after = ShenronMusicPacket.deathAfterglow(level);
        SCENES.entrySet().removeIf(entry -> {
            UUID id = entry.getKey();
            if (live != null && id.equals(live.packet().bossId()) || after != null && id.equals(after.packet().bossId())
                    || time <= entry.getValue().seen + 3) return false;
            CovenantParticles.stop(level, id);
            ACTORS.remove(id);
            return true;
        });
        ACTORS.entrySet().removeIf(entry -> !SCENES.containsKey(entry.getKey()) && frame - entry.getValue().frame > 3);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event)) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (world != level) reset(level);
        var live = ShenronMusicPacket.lastCovenant(level);
        var after = ShenronMusicPacket.deathAfterglow(level);
        float partial = CinematicRenderPipeline.partialTick(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (live != null) draw(event, live.packet().bossId(), live.packet().deathScene(),
                live.ticks(level.getGameTime()) + partial, partial);
        if (after != null) draw(event, after.packet().bossId(), after.packet().deathScene(),
                END + ShenronMusicPacket.afterglowAge(level, after) + partial, partial);
        {
            Vec3 camera = event.getCamera().getPosition();
            for (var beat : LEGACY_BEATS.values()) {
                if (beat.origin().distanceToSqr(camera) > 80 * 80) continue;
                float age = level.getGameTime() - beat.tick() + partial;
                if (beat.beat() == ShenronLifecycleVfxPacket.Beat.DEATH_LANDING)
                    shock(beat.boss(), beat.origin().add(0, .038, 0), age, 6, 128);
                else if (beat.wave() % 4 == 0)
                    model(beat.boss(), CORE, 130 + beat.wave(), beat.origin().add(0, age * .05, 0), IDENTITY,
                            1.45, 1.45, 1.45, power(age, -1, 4, 9, 24) * .31, age);
            }
        }
        for (var entry : ACTORS.entrySet()) {
            var actor = entry.getValue();
            if (actor.frame != frame) continue;
            if (actor.sovereign && (live == null || !entry.getKey().equals(live.packet().bossId()))) {
                Vec3 at = actor.feet.subtract(0, rise(actor.age), 0);
                draw(event, entry.getKey(), new DeathScene(at, 0, 0, at.y, 0, null), actor.age, partial);
            } else if (!actor.sovereign) legacy(entry.getKey(), actor);
        }
    }

    private static void draw(RenderLevelStageEvent event, UUID id, DeathScene data, float age, float partial) {
        if (age < 0 || age >= END + AFTERGLOW) return;
        var state = SCENES.computeIfAbsent(id, ignored -> new Scene());
        if (state.start != data.startTick()) {
            state.previous = Float.NaN;
            state.grip = null;
            state.coreOffset = null;
            state.swordBreakAt = null;
            state.start = data.startTick();
        }
        float previous = state.previous;
        state.previous = Math.max(Float.isNaN(previous) ? age : previous, age);
        state.seen = world.getGameTime();
        Vec3 floor = data.origin();
        Vec3 eye = event.getCamera().getPosition();
        double range = Math.min(148, ShenronSovereignDeathRenderer.radius(data.layout()) + 39);
        var bounds = new AABB(floor, floor.add(0, 52, 0)).inflate(range, 8, range);
        if (data.departure() != null && age < RECALL_ARRIVE)
            bounds = bounds.minmax(new AABB(data.departure(), data.departure()).inflate(6));
        if (!bounds.contains(eye) && !event.getFrustum().isVisible(bounds)
                || bounds.distanceToSqr(eye) > 26 * 26) return;
        var actor = ACTORS.get(id);
        Vec3 predicted = data.body(age);
        Vec3 core = point(actor, "sovereign_core");
        if (core != null && actor.frame == frame) state.coreOffset = core.subtract(actor.feet);
        if (core == null || actor.frame != frame)
            core = state.coreOffset == null ? ShenronSovereignDeathRenderer.bindCore(predicted, data.yaw(), age)
                    : predicted.add(state.coreOffset);
        var mc = Minecraft.getInstance();
        boolean reduced = CinematicMaterials.reduced() || mc.options.particles().get().getId() == 2
                || eye.distanceToSqr(floor) > 88 * 88;
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        if (data.departure() != null && age < RECALL_ARRIVE + 9) {
            ShenronSovereignDeathRenderer.drawDeparture(pose, buffers, data, eye, age);
            recall(id, data, age, previous, reduced);
        }
        if (actor != null && actor.frame == frame && (age <= SWORD_RELEASE || state.grip == null && age < SWORD_BREAK)) {
            var current = actor.bones.get("giant_sword_grip");
            if (current != null) state.grip = current;
        }
        Vec3 focus = core == null ? predicted : core;
        var sword = ShenronSovereignDeathRenderer.sword(state.grip, focus, data.yaw(), age, data.origin().y);
        if (sword != null) {
            state.swordBreakAt = sword.tip();
            ShenronSovereignDeathRenderer.drawSword(pose, buffers, sword, eye, age, partial,
                    LevelRenderer.getLightColor(world, BlockPos.containing(sword.hilt())));
            blade(id, sword, focus, age, previous, reduced);
        }
        if (state.swordBreakAt != null && !reduced && core != null && age >= SWORD_BREAK && age < ECHOES + 5) {
            double draw = power(age, SWORD_BREAK, SWORD_BREAK + 4, ECHOES - 4, ECHOES + 5);
            Vec3 center = state.swordBreakAt.lerp(core, smooth(age, SWORD_BREAK + 2, ECHOES + 5));
            particles(id, WAKE, 19, center, draw * .65, 0);
            beam(id, FLOW, 19, center, core, .55, draw);
        }
        if (age >= ECHOES && age < FAREWELL + 1) {
            for (int i = 0; i < 5; i++) {
                var memory = ShenronSovereignDeathRenderer.memory(i, focus, age);
                if (memory == null) continue;
                ShenronSovereignDeathRenderer.drawMemory(pose, buffers, memory, focus, eye);
                if (!reduced) {
                    var at = memory.feet().add(0, memory.scale(), 0);
                    particles(id, WAKE, 40 + i, at, memory.alpha() * .72, 0);
                    particles(id, ASH, 40 + i, at, memory.alpha() * .55, 0);
                    if (core != null) beam(id, FLOW, 40 + i, at, core, .29, power(memory.age(), 18, 26, 32, 43));
                }
            }
        }
        arena(id, data, core, age, previous, reduced);
        if (core != null && age < END) spirit(id, actor, core, age, previous, reduced);
    }

    private static void recall(UUID id, DeathScene data, float age, float old, boolean reduced) {
        Vec3 start = data.departure();
        Vec3 end = data.origin();
        Vec3 moving = recallPosition(start, end, age);
        double flow = power(age, 5, 16, 48, 62);
        model(id, CORE, 16, moving, IDENTITY, .78, 1.6, .78, flow * .58, age);
        particles(id, WAKE, 16, moving, flow, 0);
        if (!reduced) {
            particles(id, ASH, 16, start, power(age, 0, 9, 16, 27), 0);
            particles(id, INTAKE, 17, end.add(0, .7, 0), power(age, 25, 39, 52, 64), 0);
        }
        if (crossed(old, age, RECALL_DEPART)) particles(id, SPARKS, 16, start, .72, 26);
    }

    private static void blade(UUID id, ShenronSovereignDeathRenderer.Sword sword, Vec3 core, float age,
                              float previous, boolean reduced) {
        double wake = power(age, SWORD, SWORD + 22, SWORD_BREAK, SWORD_BREAK + 8);
        beam(id, FLOW, 17, sword.tip(), sword.hilt(), .57, wake * .74);
        if (!reduced) particles(id, WAKE, 18, sword.edge(), wake * .78, 0);
        if (crossed(previous, age, SWORD_BREAK)) {
            particles(id, SHARDS, 18, sword.tip(), .96, 33);
            particles(id, SPARKS, 18, sword.edge(), .83, 28);
        }
        if (age >= SWORD_RELEASE && age < ECHOES)
            beam(id, LIGHTNING, 18, sword.hilt(), core, .49, power(age, SWORD_RELEASE, SWORD_BREAK - 4, SWORD_BREAK + 1, ECHOES));
    }

    private static void arena(UUID id, DeathScene data, Vec3 core, float age, float previous, boolean reduced) {
        Vec3 floor = data.rewardOrigin().add(0, .038, 0);
        double radius = ShenronSovereignDeathRenderer.radius(data.layout());
        double seal = power(age, TREMBLE - 7, 145, END - 18, END + AFTERGLOW);
        plane(id, SEAL, 0, floor, 9.5 + radius * .094, -age * .002, seal * .94, age);
        plane(id, SCRIPT, 0, floor.add(0, .017, 0), 9 + radius * .09, age * .004, seal * .83, age);
        double fracture = Math.max(power(age, 7, 29, 100, 188), power(age, RELEASE, RELEASE + 7, 635, 691));
        plane(id, FRACTURE, 0, floor.add(0, .025, 0), 8.2 + 8 * smooth(age, RELEASE, DISSOLVE), .33, fracture * .76, age);
        shock(id, floor, age - 52, 13, 1);
        shock(id, floor, age - SWORD_BREAK, 18, 2);
        shock(id, floor, age - RELEASE, radius, 3);
        if (crossed(previous, age, 52)) particles(id, DUST, 0, floor, .85, 38);
        if (crossed(previous, age, RELEASE)) particles(id, DUST, 1, floor, .92, 38);
        double stormPower = storm(age) * (1 - .88 * smooth(age, FAREWELL, SILENCE));
        if (stormPower > .008) {
            double span = Math.min(45, radius * .56);
            for (int i = 0; i < (reduced ? 2 : 3); i++) {
                double turn = (Math.min(age, SILENCE) * (.006 + i * .002) + i * 2.1) * (i == 1 ? -1 : 1);
                model(id, CLOUD, i, data.origin().add(0, 24 + i * 5.2 + 12 * smooth(age, RELEASE, DISSOLVE), 0),
                        new Quaternionf().rotateY((float) turn), span + 7 * i, 2.8 + i * 1.4, span + 7 * i,
                        stormPower * (.88 - .12 * i), age);
            }
            if (!reduced)
                beam(id, LIGHTNING, 7, data.origin().add(-17, 28, 9), data.origin().add(17, 30, -8), 1.1,
                        stormPower * Math.pow(.5 + .5 * Math.sin(age * .76), 7) * (1 - smooth(age, 506, SILENCE)));
        }
        double aperture = power(age, 152, 230, RELEASE + 4, 668);
        if (aperture > .008) {
            Vec3 gate = data.origin().add(0, 20.1, 0);
            double size = 2.6 + 7.7 * aperture;
            model(id, PORTAL, 0, gate, IDENTITY, size, .75, size, aperture * .90, age);
            model(id, RIM, 0, gate.add(0, .023, 0), IDENTITY, size, .75, size, aperture * .82, age);
            if (!reduced && CinematicMaterials.enhancements())
                model(id, REFRACTION, 0, gate.add(0, .027, 0), IDENTITY, size, .75, size, aperture * .45, age);
        }
        if (core != null) pillars(id, data, core, age, reduced);
        if (age >= END && !reduced)
            particles(id, ASH, 90, floor.add(0, .7, 0), Math.pow(1 - smooth(age, END, END + AFTERGLOW), 2) * .7, 0);
    }

    private static void pillars(UUID id, DeathScene data, Vec3 core, float age, boolean reduced) {
        var pillars = CovenantPillars.forLayout(data.layout());
        for (int i = 0; i < pillars.size(); i++) {
            var pillar = pillars.get(i);
            if (reduced && (i & 1) != 0) continue;
            double delay = CovenantPillars.ignitionTick(pillars.size() - 1 - i, pillars.size()) * .68;
            float time = (float) (age - delay);
            Vec3 tip = pillar.tip();
            Vec3 down = new Vec3(tip.x, pillar.shaftBase() + .1, tip.z);
            double charge = power(time, 86, 123, 419, 499);
            beam(id, FLOW, 70 + i, tip, down, pillar.shaftRadius() * 1.9, charge * .76);
            beam(id, FLOW, 80 + i, tip, core, .92, charge * power(time, 106, 154, 403, 466));
            if (age >= RELEASE)
                beam(id, LIGHTNING, 70 + i, tip, core, 1.05, power(age, RELEASE, RELEASE + 4, RELEASE + 9, DISSOLVE) * .75);
        }
    }

    private static void spirit(UUID id, Actor actor, Vec3 core, float age, float previous, boolean reduced) {
        boolean visiblePose = actor != null && actor.frame == frame;
        double pulse = power(age, LAST_HEARTBEAT - 2, LAST_HEARTBEAT + 2, LAST_HEARTBEAT + 3, RELEASE);
        double squeeze = smooth(age, SILENCE, RELEASE);
        double glow = power(age, 10, 65, RELEASE, RELEASE + 8);
        double size = .51 - .31 * squeeze + .14 * pulse;
        model(id, CORE, 0, core, IDENTITY, size, size, size, glow * (.64 + pulse * .28), age);
        if (!reduced && age < RELEASE) {
            particles(id, INTAKE, 0, core, power(age, 64, 146, SILENCE, LAST_HEARTBEAT) * .68, 0);
            model(id, CORE, 7, core, IDENTITY, .58 + pulse * .71, .58 + pulse * .71,
                    .58 + pulse * .71, pulse * .39, age);
        }
        double stream = power(age, RELEASE - 1, RELEASE + 7, DISSOLVE, END - 8);
        double height = (12 + 36 * smooth(age, RELEASE, RELEASE + 18)) * (1 - .72 * smooth(age, DISSOLVE, END));
        double width = .58 + 1.65 * smooth(age, RELEASE, RELEASE + 12) * (1 - .88 * smooth(age, DISSOLVE, END));
        if (stream > .008) {
            model(id, WHITE_CORE, 0, core, IDENTITY, width * .36, height, width * .36, stream * .61, age);
            model(id, COLUMN, 0, core, IDENTITY, width, height, width, stream * .80, age);
            model(id, RIBBON, 0, core, new Quaternionf().rotateY(age * .10F), width * 1.23, height * .97,
                    width * 1.23, stream * .76, age);
            if (!reduced) {
                beam(id, LIGHTNING, 0, core, core.add(.32, height * .79, -.22), .72,
                        stream * Math.pow(.55 + .45 * Math.sin(age * .56), 4));
                model(id, MIST, 0, core, IDENTITY, 1.8, .88, 1.8, stream * .42, age);
            }
        }
        if (crossed(previous, age, RELEASE)) {
            particles(id, ASCENT, 0, core, .94, 40);
            if (!reduced) particles(id, SPARKS, 2, core, .85, 27);
        }
        if (age >= DISSOLVE && age < END) {
            int wave = (int) (age - DISSOLVE) / XP_INTERVAL;
            int cue = rewardTick(wave);
            if (crossed(previous, age, cue) && (wave == 0 || wave % 4 == 0)) {
                Vec3 head = point(actor, "death_xp_origin");
                if (head != null) particles(id, SPARKS, 200 + wave, head, wave == 0 ? .72 : .39, 24);
            }
        }
        if (!visiblePose) return;
        Vec3 crown = point(actor, "void_armor_crown");
        if (crown != null && crossed(previous, age, 106)) particles(id, SHARDS, 4, crown, .88, 34);
        if (!reduced && crown != null) particles(id, ASH, 8, crown, power(age, 74, 114, 166, 200) * .65, 0);
        if (!reduced) for (int i = 0; i < LIMBS.length; i++) {
            Vec3 point = point(actor, LIMBS[i]);
            if (point == null) continue;
            int start = DISSOLVE + i * 13;
            double opacity = power(age, start, start + 6, start + 13, start + 21);
            particles(id, ASH, 20 + i, point, opacity, 0);
        }
        for (String eye : new String[]{"sovereign_eye_left", "sovereign_eye_right"}) {
            Vec3 point = point(actor, eye);
            if (point != null) {
                double life = (1 - smooth(age, END - 9, END)) * (.26 + .4 * pulse);
                model(id, CORE, eye.endsWith("left") ? 2 : 3, point, IDENTITY, .12, .12, .12, life, age);
            }
        }
    }

    private static void legacy(UUID id, Actor actor) {
        var state = SCENES.computeIfAbsent(id, ignored -> new Scene());
        state.seen = world.getGameTime();
        float old = state.previous;
        float age = actor.age;
        state.previous = age;
        Vec3 core = point(actor, "chest");
        if (actor.landing || core == null) return;
        if (actor.charging) {
            double glow = smooth(age, 0, 152) * (1 - smooth(age, 185, 196));
            model(id, CORE, 110, core, IDENTITY, .25 + glow, .25 + glow, .25 + glow, glow * .62, age);
            particles(id, INTAKE, 110, core, glow * .75, 0);
        } else {
            if (crossed(old, age, 1) || old > age && age < 4) particles(id, DUST, 110, actor.feet, .82, 35);
            shock(id, actor.feet, age, 14, 110);
            double glow = power(age, 24, 105, 370, 402);
            model(id, CORE, 111, core, IDENTITY, .68, .68, .68, glow * .66, age);
            particles(id, ASH, 111, core, glow * .65, 0);
            if (crossed(old, age, 398)) particles(id, ASCENT, 111, core, .92, 40);
        }
    }

    private static Vec3 point(Actor actor, String name) {
        var matrix = actor == null ? null : actor.bones.get(name);
        return matrix == null ? null : new Vec3(matrix.getTranslation(new Vector3f()));
    }

    private static boolean crossed(float previous, float age, int cue) {
        return previous < cue && age >= cue && age < cue + 5;
    }

    private static double power(float age, int from, int peak, int hold, int end) {
        return smooth(age, from, peak) * (1 - smooth(age, hold, end));
    }

    private static void shock(UUID id, Vec3 floor, float age, double radius, int slot) {
        double opacity = power(age, -1, 3, 13, 36);
        double reach = .8 + radius * (1 - Math.pow(1 - Math.clamp(age / 36, 0, 1), 2.3));
        plane(id, SHOCK, slot, floor.add(0, .03, 0), reach, .41, opacity * .76, age);
    }

    private static void plane(UUID id, CovenantParticles.Departure effect, int slot, Vec3 at,
                              double size, double yaw, double alpha, float age) {
        if (alpha > .008) model(id, effect, slot, at, new Quaternionf().rotateY((float) yaw), size, 1, size, alpha, age);
    }

    private static void model(UUID id, CovenantParticles.Departure effect, int slot, Vec3 at, Quaternionf rotation,
                              double x, double y, double z, double alpha, float age) {
        if (alpha <= .008) return;
        CovenantMeshes.submit(id, effect, slot, at, rotation, x, y, z, alpha, age);
    }

    private static void beam(UUID id, CovenantParticles.Departure effect, int slot, Vec3 from, Vec3 to,
                             double width, double alpha) {
        if (alpha <= .008) return;
        Vec3 axis = to.subtract(from);
        double length = axis.length();
        if (length < .03) return;
        var unit = axis.scale(1 / length);
        model(id, effect, slot, from, new Quaternionf().rotationTo(0, 0, -1,
                        (float) unit.x, (float) unit.y, (float) unit.z),
                width, width, length / 3, alpha, world.getGameTime() % 1200);
    }

    private static void particles(UUID id, CovenantParticles.Departure effect, int slot, Vec3 at, double alpha, int hold) {
        if (alpha > .008) CovenantParticles.place(world, id, effect, slot, at, IDENTITY,
                1, 1, 1, (float) alpha, 0, hold);
    }
}
