package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverDiveSlamPacket;
import com.bich.shenron.combat.LindverDiveSlamPacket.Stage;
import com.bich.shenron.combat.LindverMidSkillRules;
import com.bich.shenron.entity.LindverEntity;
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
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.surface;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** Draws the locked landing footprint and server-observed flight using depth-tested world meshes. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverDiveSlamRenderer {
    private static final int MAX_CASTS = 16, WAKE_TICKS = 10, IMPACT_TICKS = 36;
    private static final LinkedHashMap<UUID, Scene> SCENES = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Wake(Vec3 feet, Vec3 movement, long tick) {}
    private record Ghost(Vec3 origin, long tick, float[] points) {}
    private static final class Scene {
        LindverDiveSlamPacket cue;
        AABB bounds;
        final ArrayDeque<Wake> wake = new ArrayDeque<>();
        final ArrayDeque<Ghost> ghosts = new ArrayDeque<>();
        Scene(LindverDiveSlamPacket cue) {
            this.cue = cue;
            bounds = new AABB(cue.landing(), cue.feet()).inflate(cue.radius() + .5, 4.5, cue.radius() + .5);
        }

        boolean live(double now) {
            double age = now - cue.tick();
            boolean recent = age < switch (cue.stage()) {
                case IMPACT -> IMPACT_TICKS;
                case CANCEL -> 5;
                case DIVE -> WAKE_TICKS + 4;
                default -> 52;
            };
            if (recent) return true;
            // A frozen action keeps its warning until the native pose leaves the dive.
            if (cue.stage() == Stage.CANCEL || cue.stage() == Stage.IMPACT || age >= 300
                    || !(level.getEntity(cue.entityId()) instanceof LindverEntity actor)
                    || !actor.getUUID().equals(cue.actor()) || !actor.isAlive()) return false;
            return actor.getMidSkillPose() == LindverMidSkillRules.DIVE_FLIGHT || actor.getMidSkillPose() == LindverMidSkillRules.DIVE_STRIKE;
        }
    }

    private LindverDiveSlamRenderer() {}

    @SubscribeEvent public static void receive(LindverDiveSlamPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        Scene scene = SCENES.get(cue.cast());
        if (scene == null) {
            if (cue.stage() == Stage.CANCEL) return;
            if (SCENES.size() == MAX_CASTS) SCENES.pollFirstEntry();
            scene = new Scene(cue);
            SCENES.put(cue.cast(), scene);
        } else if (scene.cue.step() >= cue.step() || scene.cue.stage() == Stage.IMPACT || scene.cue.stage() == Stage.CANCEL) return;
        scene.cue = cue;
        if (cue.stage() == Stage.DIVE || cue.stage() == Stage.IMPACT) {
            if (scene.wake.isEmpty()) scene.wake.add(new Wake(cue.feet().subtract(cue.movement()), cue.movement(), cue.tick() - 1));
            if (scene.wake.size() >= 10) scene.wake.removeFirst();
            scene.wake.addLast(new Wake(cue.feet(), cue.movement(), cue.tick()));
            scene.bounds = scene.bounds.minmax(new AABB(cue.feet(), cue.feet()).inflate(2.5));
        }
        if (cue.stage() == Stage.IMPACT && scene.live(level.getGameTime())) {
            if (level.getGameTime() - cue.tick() < 5) {
                var surface = level.getBlockState(BlockPos.containing(cue.landing().add(0, -.10, 0)));
                var at = cue.landing().add(0, .06, 0);
                if (LindverRenderer.standalone(level, cue.entityId())) {
                BossCombatVfx.cue(level, "debris", cue.actor(), cue.cast().getLeastSignificantBits(), cue.tick(),
                        at, 24, 1.5, new SharedVfx.Contact(at, new Vec3(0, 1, 0), surface, 2.4), true,
                        SharedVfx.Profile.SHADOW);
            }
            }
        }
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        SCENES.clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        SCENES.values().removeIf(scene -> !scene.live(now));
        for (var scene : SCENES.values()) {
            scene.wake.removeIf(wake -> now - wake.tick > WAKE_TICKS);
            scene.ghosts.removeIf(ghost -> now - ghost.tick > 8);
        }
    }

    private static Scene diving(LindverEntity entity) {
        if (level != entity.level()) return null;
        for (var scene : SCENES.values())
            if (scene.cue.stage() == Stage.DIVE && scene.cue.entityId() == entity.getId()
                    && scene.cue.actor().equals(entity.getUUID())) return scene;
        return null;
    }

    static boolean capturePose(LindverEntity entity, Vec3 feet) {
        if (SCENES.isEmpty() || CinematicMaterials.reduced()) return false;
        Scene scene = diving(entity);
        if (scene == null) return false;
        Ghost last = scene.ghosts.peekLast();
        return entity.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 36 * 36
                && (last == null || level.getGameTime() - last.tick >= 2 && feet.distanceToSqr(last.origin) > .16);
    }

    static void pose(LindverEntity entity, Vec3 feet, float[] points) {
        Scene scene = diving(entity);
        if (scene == null) return;
        if (scene.ghosts.size() == 3) scene.ghosts.removeFirst();
        scene.ghosts.addLast(new Ghost(feet, level.getGameTime(), points));
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (SCENES.isEmpty() || level == null || level != Minecraft.getInstance().level || !SkillMeshes.frame(event)) return;
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        int echoes = 6;
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        for (var scene : SCENES.values()) {
            var cue = scene.cue;
            if (!scene.live(now) || !event.getFrustum().isVisible(scene.bounds)
                    || cue.landing().distanceToSqr(eye) > LindverDiveSlamPacket.RANGE * LindverDiveSlamPacket.RANGE) continue;
            double age = Math.max(0, now - cue.tick());
            Vec3 landing = cue.landing().add(0, .06, 0);
            double radius = cue.radius();
            if (cue.stage() == Stage.IMPACT) {
                double fade = 1 - age / IMPACT_TICKS;
                SkillMeshes.ground(SkillMeshes.Asset.ULTIMATE_CRATER, cue.cast(), landing, radius, radius,
                        fade, age, SkillMeshes.Priority.CUE);
                double reach = radius * SharedVfx.Easing.EASE_OUT.apply(age / 14);
                SkillMeshes.ground(SkillMeshes.Asset.AWAKENING_SHOCK, cue.cast(), landing.add(0, .03, 0),
                        reach, reach, fade * fade, age, SkillMeshes.Priority.BODY);
            } else if (cue.stage() == Stage.WARNING || cue.stage() == Stage.DIVE) {
                SkillMeshes.ground(SkillMeshes.Asset.LINDVER_SIGIL, cue.cast(), landing,
                        radius, radius, cue.stage() == Stage.DIVE ? .94 : .62, age, SkillMeshes.Priority.CUE);
            }
            if (CinematicMaterials.reduced()) continue;
            if (scene.wake.size() >= 2) {
                Wake first = scene.wake.getFirst(), last = scene.wake.getLast();
                SkillMeshes.beam(SkillMeshes.Asset.ABSORPTION_FLOW, cue.cast(), first.feet, last.feet,
                        .45, .72 * (1 - (now - last.tick) / WAKE_TICKS), age, SkillMeshes.Priority.BODY);
                if (cue.stage() == Stage.DIVE)
                    PhotonSkillVfx.trail(level, cue.cast(), last.feet, WAKE_TICKS, .34f, "textures/vfx/skills/trail_barrage.png");
            }
            for (var ghost : scene.ghosts) {
                if (echoes-- <= 0) break;
                var echo = new LindverPhantomRenderer.Frame(ghost.origin, ghost.tick, ghost.points);
                LindverPhantomRenderer.silhouette(buffers.getBuffer(SILVER), pose, echo, ghost.origin.subtract(eye),
                        color(.28 * (1 - (now - ghost.tick) / 8), 0xbb83ff), 0);
            }
        }
        buffers.endBatch(SILVER);
    }
}
