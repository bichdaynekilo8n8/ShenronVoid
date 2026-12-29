package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.client.renderer.CovenantParticles.Summon;
import com.bich.shenron.client.renderer.layer.CovenantGripLayer;
import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.AltarSigilPacket;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.CovenantPillars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;

import java.util.UUID;

import static com.bich.shenron.client.renderer.CovenantParticles.Summon.*;
import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** Translates the socket and encounter clocks into native attachment transforms. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CovenantVisuals {
    private static final Vec3 CORE = AltarEncounter.anchor();
    private static final Vec3 GATE = CORE.add(PORTAL_CENTER);
    private static final Quaternionf IDENTITY = new Quaternionf();
    private static final AABB MACHINE = new AABB(CORE, CORE).inflate(9);
    private static final AABB ARENA = new AABB(CORE, GATE).inflate(108, 8, 108);
    private static final Vec3 FLOOR = CORE.add(0, .035, 0);
    private static final int SPLINTER = 13;
    private static final int SOCKET = 100;
    private static final String[] AURA_BONES = {"right_shoulder", "left_shoulder", "left_hand", "right_foot", "left_foot"};
    private static final Vec3[] LANDING = new Vec3[2];
    private static ClientLevel world;
    private static UUID ritual;
    private static UUID socket;
    private static long ritualStart, chargeStart, shatterStart;
    private static double lastAge, lastShatter, cancelled = -100;
    private static double cancelPower;
    private static Vec3 channelOrigin;
    private static Vec3 swordContact;
    private static boolean wasCharging;

    private CovenantVisuals() {}

    @EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
    public static final class Reload {
        private Reload() {}

        @SubscribeEvent
        public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) resources -> {
                CovenantParticles.clear(null);
            });
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var current = Minecraft.getInstance().level;
        if (world != current) reset(current);
        CovenantParticles.tick(current);
        if (current == null) return;
        var scene = CovenantPacket.scene(current);
        if (ritual != null && (scene == null || !ritual.equals(scene.id()))) {
            CovenantParticles.stop(current, ritual);
            ritual = null;
        }
        var state = AltarSigilPacket.scene(current);
        if (socket != null && (!state.available() || !socket.equals(state.id()) || state.stage() == AltarSigilPacket.Stage.SUMMONING)) {
            if (!socket.equals(ritual)) CovenantParticles.stop(current, socket);
            clearSocket();
        }
    }

    private static void reset(ClientLevel next) {
        CovenantParticles.clear(next);
        world = next;
        ritual = null;
        clearSocket();
    }

    private static void clearSocket() {
        socket = null;
        wasCharging = false;
        cancelled = -100;
        chargeStart = shatterStart = Long.MIN_VALUE;
        channelOrigin = null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event)) return;
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (world != level) reset(level);
        float partial = CinematicRenderPipeline.partialTick(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        double now = level.getGameTime() + (double) partial;
        Vec3 camera = event.getCamera().getPosition();
        boolean reduced = CinematicMaterials.reduced() || mc.options.particles().get().getId() == 2;
        var scene = CovenantPacket.scene(level);
        if (scene != null) {
            double age = now - scene.start();
            boolean same = scene.id().equals(ritual) && scene.start() == ritualStart;
            double previous = same ? lastAge : age;
            if (!same) {
                java.util.Arrays.fill(LANDING, null);
                swordContact = null;
            }
            lastAge = age;
            ritual = scene.id();
            ritualStart = scene.start();
            if (visibleFrom(scene.altarLayout(), camera) && (ARENA.contains(camera) || event.getFrustum().isVisible(ARENA))) {
                if (age >= SWORD_IMPACT && swordContact == null)
                    swordContact = age < SWORD_IMPACT + 5 ? CovenantSwordRenderer.impactPoint() : FLOOR;
                encounter(level, scene, age, previous, reduced || camera.distanceToSqr(CORE) > 68 * 68, camera);
                if (!reduced && crossedVisualCue(previous, age, SWORD_IMPACT))
                    shake(level, scene, swordContact, 24, .55F);
                if (!reduced && crossedVisualCue(previous, age, LAND))
                    shake(level, scene, CORE, 14, .29F);
            } else {
                CovenantParticles.stop(level, scene.id());
            }
        }
        if (scene == null && camera.distanceToSqr(CORE) < 50 * 50)
            socket(level, event, partial, now, reduced);
    }

    private static void socket(ClientLevel level, RenderLevelStageEvent event, float partial, double now, boolean reduced) {
        var state = AltarSigilPacket.scene(level);
        if (!state.available() || state.id() == null) return;
        var cage = ShenronSummoningCageEntity.atAltar(level);
        if (cage == null || !cage.visibleMachine()) return;
        Vec3 at = AltarSigilRenderer.socket(cage, partial);
        if (at == null) return;
        if (!state.id().equals(socket)) {
            clearSocket();
            socket = state.id();
        }
        switch (state.stage()) {
            case CHARGING -> {
                chargeStart = state.since();
                wasCharging = true;
                cancelled = -100;
                var player = state.holder() == null ? null : level.getPlayerByUUID(state.holder());
                channelOrigin = player == null ? null : player.getPosition(partial).add(0, player.getEyeHeight() * .71, 0);
                double age = now - state.since();
                double power = smooth(age, 0, 22);
                if (channelOrigin != null && event.getFrustum().isVisible(new AABB(channelOrigin, at).inflate(1)))
                    beam(level, socket, STREAM, SOCKET, channelOrigin, at, power * .67, now);
                if (event.getFrustum().isVisible(MACHINE)) {
                    plane(level, socket, RUNES, SOCKET, FLOOR, 2.8 + power * 1.8, 2.8 + power * 1.8, -age * .014, power * .71, age);
                    if (!reduced) particles(level, socket, INTAKE, SOCKET, at, power, 0);
                }
            }
            case SHATTERING -> {
                wasCharging = false;
                channelOrigin = null;
                double age = now - state.since();
                double previous = shatterStart == state.since() ? lastShatter : age;
                shatterStart = state.since();
                lastShatter = age;
                if (!event.getFrustum().isVisible(MACHINE)) return;
                if (crossedVisualCue(previous, age, SPLINTER)) {
                    particles(level, socket, SHARDS, SOCKET, at, .92, 25);
                    if (!reduced) particles(level, socket, SPARKS, SOCKET, at, .81, 23);
                }
                double release = smooth(age, SPLINTER, 29);
                plane(level, socket, SHOCK, SOCKET, FLOOR, .55 + 8 * release, .55 + 8 * release, .3,
                        envelope(age, SPLINTER, SPLINTER + 2, 23, 30) * .66, age);
            }
            case INSERTED -> {
                if (wasCharging) {
                    cancelPower = smooth(now - chargeStart, 0, 22);
                    cancelled = now;
                    wasCharging = false;
                }
                double fade = 1 - smooth(now, cancelled, cancelled + 9);
                Vec3 from = channelOrigin;
                if (from != null && fade > 0 && event.getFrustum().isVisible(new AABB(from, at).inflate(1)))
                    beam(level, socket, STREAM, SOCKET, from, at.lerp(from, (1 - fade) * .48), fade * cancelPower * .67, now);
                if (fade > 0 && event.getFrustum().isVisible(MACHINE)) {
                    plane(level, socket, RUNES, SOCKET, FLOOR, 2.8 + fade * 1.4, 2.8 + fade * 1.4,
                            -.3 * fade, fade * cancelPower * .71, now);
                    if (!reduced) particles(level, socket, INTAKE, SOCKET, at, fade * cancelPower, 0);
                }
            }
            default -> clearSocket();
        }
    }

    private static void encounter(ClientLevel level, CovenantPacket scene, double age, double previous, boolean reduced, Vec3 camera) {
        UUID id = scene.id();
        double recovery = 1 - smooth(age, RESTORE, SILENCE);
        double seal = envelope(age, 0, 41, 415, SILENCE);
        double storm = darkness(age);
        double portal = envelope(age, RIFT, SWORD_DROP, 448, SILENCE);
        plane(level, id, ENGRAVING, 0, FLOOR, 14, 14, 0, seal * .88, age);
        plane(level, id, RUNES, 0, FLOOR.add(0, .016, 0), 13.6, 13.6, age * .0036, seal * .78, age);
        plane(level, id, VEINS, 0, FLOOR.add(0, .029, 0), 4 + 10 * smooth(age, 10, SKY), 14,
                0, envelope(age, 5, 36, 142, 240) * .76, age);
        plane(level, id, CROWN, 0, FLOOR.add(0, .043, 0), 6.2, 6.2, 0, seal * .85, age);
        if (!reduced) particles(level, id, MIST, 0, CORE.add(0, .86, 0), seal * .42, 0);

        pillars(level, scene, age, recovery, reduced, camera);
        if (storm > 0) {
            int layers = reduced ? 2 : 3;
            for (int i = 0; i < layers; i++) {
                double phase = (i % 2 == 0 ? age : -age) * (.004 + .003 * i) + i * 1.64;
                mesh(level, id, CLOUD, i, GATE.add(0, 7 + 4.1 * i - 3.6 * storm, 0),
                        new Quaternionf().rotateY((float) phase), 22 + i * 9, 2.7 + i * 2, 24 + i * 11,
                        storm * (.82 - i * .13), age);
            }
            if (!reduced) {
                particles(level, id, STONES, 0, CORE.add(0, 8.4, 0), storm * .84, 0);
                double lightning = envelope(age, 116, 141, 320, 384) * Math.pow(.5 + .5 * Math.sin(age * .65), 5);
                beam(level, id, LIGHTNING, 0, GATE.add(-15, 10, 8), GATE.add(17, 8, -11), lightning * .54, age);
                beam(level, id, STREAM, 0, GATE.add(9, 16, -7), GATE.add(12, 4, -4), storm * .37, age);
            }
        }

        if (portal > 0) {
            double opening = smooth(age, RIFT, SWORD_DROP);
            double closure = 1 - smooth(age, 455, SILENCE);
            double x = PORTAL_RADIUS / .74 * (.18 + .82 * opening) * closure;
            double z = PORTAL_RADIUS / .74 * (.08 + .92 * opening) * closure;
            mesh(level, id, PORTAL, 0, GATE, IDENTITY, x, .75, z, portal, age);
            mesh(level, id, RIM, 0, GATE.add(0, .021, 0), IDENTITY, x * 1.015, .75, z * 1.015, portal * .85, age);
            if (!reduced) {
                particles(level, id, INTAKE, 0, GATE, portal * .59, 0);
                if (CinematicMaterials.enhancements())
                    mesh(level, id, REFRACTION, 0, GATE.add(0, .029, 0), IDENTITY,
                            x * 1.02, .75, z * 1.02, portal * .54, age);

            }
        }

        var blade = CovenantSwordRenderer.sample(id);
        if (blade != null) {
            double wake = envelope(age, SWORD_DROP, SWORD_DROP + 9, SWORD_IMPACT, SWORD_IMPACT + 7);
            particles(level, id, WAKE, 0, blade.tip(), wake, 0);
            if (!reduced) particles(level, id, WAKE, 1, blade.edge(), wake * .68, 0);
            Vec3 grip = CovenantGripLayer.point(id, "giant_sword_grip");
            if (grip != null)
                beam(level, id, STREAM, 1, grip, blade.hilt(), envelope(age, 408, GRIP_ALIGN, GRIP - 4, GRIP) * .88, age);
        }
        Vec3 impact = swordContact == null ? FLOOR : swordContact;
        if (crossedVisualCue(previous, age, SWORD_IMPACT)) {
            particles(level, id, DUST, 0, impact, .94, 30);
            if (!reduced) {
                particles(level, id, SHARDS, 0, impact, .94, 25);
                particles(level, id, SPARKS, 0, impact, 1, 25);
                particles(level, id, EJECTA, 0, impact, .81, 19);
            }
        }
        surfaceImpact(level, id, 0, impact, age - SWORD_IMPACT, 23, true);
        actor(level, id, age, previous, reduced);
    }

    private static void pillars(ClientLevel level, CovenantPacket scene, double age, double recovery, boolean reduced, Vec3 camera) {
        var pillars = CovenantPillars.forLayout(scene.altarLayout());
        for (int i = 0; i < pillars.size(); i++) {
            var pillar = pillars.get(i);
            Vec3 tip = pillar.tip();
            if (camera.distanceToSqr(tip) > 140 * 140) continue;
            double local = age - CovenantPillars.ignitionTick(i, pillars.size());
            if (local < 0) continue;
            Vec3 outward = tip.subtract(CORE).multiply(1, 0, 1).normalize();
            Vec3 nearSide = tip.subtract(outward.scale(pillar.shaftRadius() + .18));
            Vec3 floor = new Vec3(nearSide.x, pillar.shaftBase() + .09, nearSide.z);
            Vec3 current = FLOOR.lerp(floor, smooth(local, 0, 13));
            if (local < 17) {
                double y = ground(level, current, (int) Math.ceil(Math.max(tip.y, current.y) + 2));
                if (Double.isFinite(y))
                    plane(level, scene.id(), FLARE, 20 + i, new Vec3(current.x, y, current.z), 1.85, 1.05,
                            Math.atan2(outward.x, outward.z), envelope(local, 0, 4, 12, 17) * .8, local);
            }
            Vec3 rising = floor.lerp(nearSide, smooth(local, 12, 29));
            beam(level, scene.id(), STREAM, 20 + i, floor, rising,
                    envelope(local, 12, 24, 39, 90) * .8 * recovery, age + i);
            double glow = smooth(local, 23, 33) * recovery;
            plane(level, scene.id(), FLARE, 40 + i, tip.add(0, .07, 0), 1.45, 1.45, age * .016, glow * .68, age);
            Vec3 target = tip.lerp(GATE.add(0, 6, 0), smooth(age, 102 + i, 178 + i));
            if (!reduced || i % 2 == 0)
                beam(level, scene.id(), STREAM, 40 + i, tip, target, glow * envelope(age, SKY, 138, 248, 342) * .76, age + i);
        }
    }

    private static double ground(ClientLevel level, Vec3 current, int top) {
        var pos = BlockPos.containing(current.x, top, current.z).mutable();
        if (!level.hasChunkAt(pos)) return Double.NaN;
        for (int y = top; y >= Math.max(-12, current.y - 10); y--) {
            pos.setY(y);
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y) + .048;
        }
        return Double.NaN;
    }

    private static void actor(ClientLevel level, UUID id, double age, double previous, boolean reduced) {

        double eyes = envelope(age, EMERGE, EMERGE + 12, SILENCE - 5, SILENCE);
        for (int i = 0; i < 2; i++) {
            Vec3 eye = CovenantGripLayer.point(id, i == 0 ? "covenant_eye_left" : "covenant_eye_right");
            if (eye != null && eye.y < GATE.y)
                mesh(level, id, EYE, i, eye, IDENTITY, .18, .10, .10, eyes * .9, age);
        }
        double aura = envelope(age, EMERGE + 7, 353, LAND + 4, GRIP_ALIGN);
        if (!reduced && aura > .01) {
            for (int i = 0; i < AURA_BONES.length; i++) {
                Vec3 at = CovenantGripLayer.point(id, AURA_BONES[i]);
                if (at != null && at.y < GATE.y - .6)
                    CovenantParticles.place(level, id, INTAKE, 60 + i, at, IDENTITY,
                            .29F, .39F, .29F, (float) (aura * .63), age, 0);
                if (at != null && at.y < GATE.y - .6 && crossedVisualCue(previous, age, 355) && i < 3)
                    CovenantParticles.place(level, id, SHARDS, 60 + i, at, IDENTITY,
                            .45F, .45F, .45F, .78F, age, 23);
            }
        }
        for (int i = 0; i < 2; i++) {
            if (age < LAND || age > LAND + 17) continue;
            if (LANDING[i] == null) {
                Vec3 foot = CovenantGripLayer.point(id, i == 0 ? "right_foot" : "left_foot");
                if (foot == null) continue;
                double y = ground(level, foot, (int) Math.floor(foot.y + .12));
                if (!Double.isFinite(y)) continue;
                LANDING[i] = new Vec3(foot.x, y, foot.z);
                if (crossedVisualCue(previous, age, LAND)) particles(level, id, DUST, 4 + i, LANDING[i], .74, 27);
            }
            surfaceImpact(level, id, 4 + i, LANDING[i], age - LAND, 5.7, false);
        }
    }



    private static void surfaceImpact(ClientLevel level, UUID id, int slot, Vec3 at, double age, double radius, boolean crack) {
        double shock = envelope(age, 0, 1.8, 8, 17);
        double reach = .65 + radius * (1 - Math.pow(1 - Math.clamp(age / 17, 0, 1), 2.6));
        plane(level, id, SHOCK, slot, at.add(0, .04, 0), reach, reach, .21, shock * .72, age);
        if (crack) {
            plane(level, id, CRACK, slot, at.add(0, .016, 0), 9.8, 8.1, .21, envelope(age, 0, 2, 74, 184) * .86, age);
            plane(level, id, FLARE, slot, at.add(0, .12, 0), 2.85, 2.35, .21, envelope(age, 0, 2, 10, 25) * .82, age);
        }
    }

    static void plane(ClientLevel level, UUID id, Summon effect, int slot, Vec3 at, double x, double z,
                      double yaw, double alpha, double age) {
        if (alpha <= .008) return;
        mesh(level, id, effect, slot, at, new Quaternionf().rotateY((float) yaw), x, 1, z, alpha, age);
    }

    private static void mesh(ClientLevel level, UUID id, Summon effect, int slot, Vec3 at, Quaternionf rotation,
                             double x, double y, double z, double alpha, double age) {
        if (alpha <= .008) return;
        CovenantMeshes.submit(id, effect, slot, at, rotation, x, y, z, alpha, age);
    }

    private static void beam(ClientLevel level, UUID id, Summon effect, int slot, Vec3 from, Vec3 to, double alpha, double age) {
        if (alpha <= .008) return;
        Vec3 axis = to.subtract(from);
        double length = axis.length();
        if (length < .04) return;
        Vec3 unit = axis.scale(1 / length);
        mesh(level, id, effect, slot, from, new Quaternionf().rotationTo(0, 0, -1, (float) unit.x, (float) unit.y,
                (float) unit.z), 1, 1, length / 3, alpha, age);
    }

    private static void particles(ClientLevel level, UUID id, Summon effect, int slot, Vec3 at, double alpha, int hold) {
        CovenantParticles.place(level, id, effect, slot, at, IDENTITY, 1, 1, 1, (float) alpha, 0, hold);
    }

    static double darkness(double age) { return envelope(age, SKY - 16, 162, 427, SILENCE); }

    private static double smooth(double age, double start, double end) {
        return ShenronSwordRules.between(age, start, end);
    }

    private static void shake(ClientLevel level, CovenantPacket scene, Vec3 at, int reach, float strength) {
        ShenronDeathCameraShake.register(level, at, 16, 0, reach, strength,
                () -> Minecraft.getInstance().level == level && CovenantPacket.scene(level) == scene);
    }
}

