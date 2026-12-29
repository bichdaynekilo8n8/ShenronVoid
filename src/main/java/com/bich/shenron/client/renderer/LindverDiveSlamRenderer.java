package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverDiveSlamPacket;
import com.bich.shenron.combat.LindverDiveSlamPacket.Stage;
import com.bich.shenron.combat.LindverMidSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Draws the locked landing footprint and server-observed flight using depth-tested world meshes. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverDiveSlamRenderer {
    private static final int BLUE = 0x83b8ff, SILVER_WHITE = 0xe1edff, VIOLET = 0xbb83ff, INK = 0x281843;
    private static final int MAX_CASTS = 16, WAKE_TICKS = 10, IMPACT_TICKS = 36;
    private static final RenderType CRACK = CinematicRenderPipeline.mesh("lindver_dive_fissure",
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/effect/lindver_dive_crack.png"),
            VertexFormat.Mode.QUADS, true, false);
    private static final LinkedHashMap<UUID, Scene> SCENES = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Wake(Vec3 feet, Vec3 movement, long tick) {}
    private record Ghost(Vec3 origin, long tick, float[] points) {}
    private record Crack(Vec3 a, Vec3 b, double width, double onset) {}
    private record Debris(Vec3 origin, Vec3 velocity, double size, double spin, int tint) {}
    private record Visible(Scene scene, boolean detail) {}

    private static final class Scene {
        LindverDiveSlamPacket cue;
        AABB bounds;
        final ArrayDeque<Wake> wake = new ArrayDeque<>();
        final ArrayDeque<Ghost> ghosts = new ArrayDeque<>();
        List<Crack> cracks = List.of();
        List<Debris> debris = List.of();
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
            var random = RandomSource.create(cue.cast().getLeastSignificantBits());
            scene.cracks = cracks(cue, random);
            scene.debris = debris(cue, random);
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
        if (SCENES.isEmpty() || level == null || level != Minecraft.getInstance().level || !CinematicRenderPipeline.translucent(event)) return;
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        var scenes = new ArrayList<Visible>();
        for (var scene : SCENES.values()) {
            double distance = scene.cue.landing().distanceToSqr(eye);
            if (scene.live(now) && distance <= LindverDiveSlamPacket.RANGE * LindverDiveSlamPacket.RANGE
                    && (event.getFrustum() == null || event.getFrustum().isVisible(scene.bounds)))
                scenes.add(new Visible(scene, distance < 36 * 36 && !CinematicMaterials.reduced()));
        }
        if (scenes.isEmpty()) return;
        var pose = new PoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer flow = buffers.getBuffer(CinematicMaterials.FLOW);
        for (var entry : scenes) trail(flow, pose, entry.scene, eye, now, partial);
        buffers.endBatch(CinematicMaterials.FLOW);

        VertexConsumer crack = buffers.getBuffer(CRACK);
        for (var entry : scenes) {
            Scene scene = entry.scene;
            if (scene.cue.stage() != Stage.IMPACT) continue;
            place(pose, scene.cue.landing(), eye);
            double age = Math.max(0, now - scene.cue.tick());
            for (Crack line : scene.cracks) texturedCrack(crack, pose, line, age);
            pose.popPose();
        }
        buffers.endBatch(CRACK);

        VertexConsumer out = buffers.getBuffer(SILVER);
        int ghostBudget = 6;
        for (var entry : scenes) {
            Scene scene = entry.scene;
            var cue = scene.cue;
            double age = Math.max(0, now - cue.tick());
            if (entry.detail) for (var ghost : scene.ghosts) {
                if (ghostBudget <= 0) break;
                ghostBudget--;
                ghost(out, pose, ghost, eye, now);
            }
            wakeCore(out, pose, scene, eye, now);
            air(out, pose, scene, eye, now);
            place(pose, cue.landing(), eye);
            if (cue.stage() == Stage.IMPACT) impact(out, pose, scene, age, entry.detail);
            else if (cue.stage() == Stage.WARNING || cue.stage() == Stage.DIVE) warning(out, pose, cue.radius(), now, cue.stage() == Stage.DIVE);
            pose.popPose();
        }
        buffers.endBatch(SILVER);

        VertexConsumer mist = buffers.getBuffer(CinematicMaterials.MIST);
        for (var entry : scenes) {
            var cue = entry.scene.cue;
            if (cue.stage() != Stage.IMPACT || !entry.detail) continue;
            double age = Math.max(0, now - cue.tick());
            place(pose, cue.landing(), eye);
            plume(mist, pose, eye.subtract(cue.landing()), age, cue.radius());
            pose.popPose();
        }
        buffers.endBatch(CinematicMaterials.MIST);
    }

    private static void place(PoseStack pose, Vec3 point, Vec3 eye) {
        pose.pushPose();
        pose.translate(point.x - eye.x, point.y - eye.y, point.z - eye.z);
    }

    private static Vec3 polar(double angle, double radius, double height) { return new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius); }

    private static void trail(VertexConsumer out, PoseStack pose, Scene scene, Vec3 eye, double now, float partial) {
        Wake tail = null;
        double height = scene.cue.height() * .51;
        Vec3 previous = null;
        double life = 0;
        for (Wake wake : scene.wake) {
            double fade = Math.clamp(1 - (now - wake.tick) / WAKE_TICKS, 0, 1);
            Vec3 point = wake.feet.subtract(eye).add(0, height, 0);
            if (previous != null) {
                double width = .26 + Math.min(1.1, wake.movement.length()) * .38;
                stripe(out, pose, previous, point, width, life, fade);
            }
            tail = wake;
            previous = point;
            life = fade;
        }
        if (tail == null || scene.cue.stage() != Stage.DIVE || now - tail.tick > 3) return;
        if (level.getEntity(scene.cue.entityId()) instanceof LindverEntity entity && scene.cue.actor().equals(entity.getUUID())) {
            Vec3 head = entity.getPosition(partial);
            if (head.distanceToSqr(tail.feet) <= 4 && head.subtract(tail.feet).dot(tail.movement) > 0)
                stripe(out, pose, previous, head.subtract(eye).add(0, height, 0), .51, life, 1);
        }
    }

    private static void stripe(VertexConsumer out, PoseStack pose, Vec3 a, Vec3 b, double width, double alpha, double next) {
        CinematicMaterials.ribbon(out, pose, a, b, Vec3.ZERO, width * alpha, width * next, 0, 1,
                color(alpha * .83, VIOLET), color(next * .90, BLUE));
        CinematicMaterials.ribbon(out, pose, a, b, Vec3.ZERO, width * .24 * alpha, width * .28 * next, 0, 1,
                color(alpha * .92, BLUE), color(next, SILVER_WHITE));
    }

    private static void wakeCore(VertexConsumer out, PoseStack pose, Scene scene, Vec3 eye, double now) {
        Vec3 last = null;
        for (var wake : scene.wake) {
            Vec3 point = wake.feet.add(0, scene.cue.height() * .57, 0).subtract(eye);
            double fade = Math.clamp(1 - (now - wake.tick) / WAKE_TICKS, 0, 1);
            if (last != null && fade > 0) {
                line(out, pose, last, point, .24 * fade, color(fade * .59, VIOLET));
                line(out, pose, last, point, .099 * fade, color(fade * .90, BLUE));
                line(out, pose, last, point, .049 * fade, color(fade * .93, SILVER_WHITE));
            }
            last = point;
        }
    }

    private static void air(VertexConsumer out, PoseStack pose, Scene scene, Vec3 eye, double now) {
        int i = 0;
        for (var wake : scene.wake) {
            double age = now - wake.tick;
            if (age < 0 || age >= 7 || i++ % 2 != 0 || wake.movement.lengthSqr() < .09) continue;
            place(pose, wake.feet.add(0, scene.cue.height() * .62, 0), eye);
            Vec3 axis = wake.movement.normalize();
            Vec3 right = axis.cross(new Vec3(0, 1, 0)).normalize();
            if (right.lengthSqr() < .01) right = new Vec3(1, 0, 0);
            Vec3 up = axis.cross(right);
            double radius = .50 + Math.min(.9, wake.movement.length()) * .35 + age * .14;
            for (int section = 0; section < 16; section++) {
                if (section % 5 == 4) continue;
                double a = section * Math.TAU / 16, b = a + .40;
                Vec3 from = right.scale(Math.cos(a) * radius).add(up.scale(Math.sin(a) * radius));
                Vec3 to = right.scale(Math.cos(b) * radius).add(up.scale(Math.sin(b) * radius));
                line(out, pose, from, to, .043, color((1 - age / 7) * .90, BLUE));
                if (section % 3 == 0)
                    line(out, pose, from, from.scale(1.48).subtract(axis.scale(.77)), .031, color((1 - age / 7) * .86, VIOLET));
            }
            pose.popPose();
        }
    }

    private static void ghost(VertexConsumer out, PoseStack pose, Ghost ghost, Vec3 eye, double now) {
        double alpha = Math.clamp(1 - (now - ghost.tick) / 8, 0, 1);
        place(pose, ghost.origin, eye);
        int tint = color(alpha * .28, BLUE);
        for (int i = 0; i + 11 < ghost.points.length; i += 12) {
            Vec3 a = vertex(ghost.points, i), b = vertex(ghost.points, i + 3);
            Vec3 c = vertex(ghost.points, i + 6), d = vertex(ghost.points, i + 9);
            tri(out, pose, a, b, c, tint);
            tri(out, pose, c, d, a, tint);
        }
        pose.popPose();
    }

    private static Vec3 vertex(float[] values, int i) { return new Vec3(values[i], values[i + 1], values[i + 2]); }

    private static void warning(VertexConsumer out, PoseStack pose, double radius, double time, boolean dive) {
        double alpha = (dive ? .72 : .52) + .18 * Math.sin(time * .35);
        pose.translate(0, .085, 0);
        ring(out, pose, radius, .074, 36, 0, color(alpha * .67, VIOLET));
        ring(out, pose, radius, .039, 36, 0, color(alpha, BLUE));
        ring(out, pose, radius * .86, .022, 18, time * .034, color(alpha, VIOLET));
        for (int i = 0; i < 8; i++) {
            double a = i * Math.TAU / 8;
            line(out, pose, polar(a, radius * .86, 0), polar(a, radius, 0), .024, color(alpha, SILVER_WHITE));
        }
    }

    private static double ease(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    private static void impact(VertexConsumer out, PoseStack pose, Scene scene, double age, boolean detail) {
        double radius = scene.cue.radius();
        double u = Math.clamp(age / 13, 0, 1), p = 1 - (1 - u) * (1 - u);
        double fade = 1 - ease((age - 5) / 19), expanding = radius * (.20 + .80 * p);
        pose.pushPose();
        pose.translate(0, .11, 0);
        ring(out, pose, radius, .058, 36, 0, color(fade * .84, BLUE));
        ring(out, pose, expanding, .087, detail ? 40 : 24, 0, color(fade * .98, SILVER_WHITE));
        ring(out, pose, expanding * .80, .059, 28, 0, color(fade, VIOLET));
        int ridges = detail ? 22 : 12;
        for (int i = 0; i < ridges; i++) {
            double a = i * Math.TAU / ridges, b = a + Math.TAU / ridges * .84;
            Vec3 rim = polar(a, expanding, 0), end = polar(b, expanding, 0);
            Vec3 crest = polar((a + b) * .5, expanding * .93, .12 + Math.sin(u * Math.PI) * .48);
            tri(out, pose, rim, end, crest, color(fade * .67, BLUE));
            line(out, pose, rim, crest, .021, color(fade * .8, SILVER_WHITE));
        }
        pose.popPose();
        double vapor = 1 - ease(age / 19);
        for (int i = 0; i < (detail ? 6 : 3); i++) {
            double a = i * Math.TAU / (detail ? 6 : 3) - age * .12;
            Vec3 root = polar(a, .38 + age * .030, .26);
            Vec3 middle = polar(a + .47, .68 + age * .033, .52 + age * .075);
            Vec3 top = polar(a + .87, .80 + age * .048, 1.17 + age * .098);
            tri(out, pose, root, middle, top, color(vapor * .33, VIOLET));
            line(out, pose, root, middle, .035, color(vapor * .51, BLUE));
        }
        int i = 0;
        for (Debris debris : scene.debris) {
            if (!detail && i++ >= 6) break;
            double height = debris.velocity.y * age - .020 * age * age;
            if (height < -.05) continue;
            Vec3 center = debris.origin.add(debris.velocity.x * age, height, debris.velocity.z * age);
            Vec3 edge = polar(age * debris.spin, debris.size, .02), other = polar(age * debris.spin + 1.8, debris.size, -.04);
            Vec3 top = center.add(0, debris.size * 1.32, 0);
            tri(out, pose, center.add(edge), center.add(other), top, color((1 - ease(age / 22)) * .91, debris.tint));
            tri(out, pose, center.subtract(edge), center.add(other), top, color((1 - ease(age / 22)) * .79, INK));
        }
    }

    private static List<Crack> cracks(LindverDiveSlamPacket cue, RandomSource random) {
        var result = new ArrayList<Crack>();
        Vec3 direction = cue.movement();
        double yaw = Math.atan2(direction.z, direction.x);
        for (int spoke = 0; spoke < 10; spoke++) {
            double angle = yaw + Math.TAU * (spoke + random.nextDouble() * .31) / 10;
            Vec3 previous = surface(cue.landing(), polar(angle, .18, 0));
            for (int segment = 1; segment <= 4; segment++) {
                double radius = cue.radius() * segment / 4;
                Vec3 next = surface(cue.landing(), polar(angle + (random.nextDouble() - .5) * .21, radius, 0));
                if (previous != null && next != null && Math.abs(previous.y - next.y) < .40) {
                    result.add(new Crack(previous, next, .23 - segment * .024, segment));
                    if (segment == 2) {
                        Vec3 fork = surface(cue.landing(), polar(angle + .29, radius * 1.51, 0));
                        if (fork != null && Math.abs(fork.y - next.y) < .40) result.add(new Crack(next, fork, .076, 3));
                    }
                }
                previous = next;
            }
        }
        return result;
    }

    private static Vec3 surface(Vec3 center, Vec3 offset) {
        Vec3 point = center.add(offset);
        if (!level.hasChunkAt(BlockPos.containing(point))) return null;
        var hit = level.clip(new ClipContext(point.add(0, .75, 0), point.add(0, -1.45, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().subtract(center).add(0, .06, 0) : null;
    }

    private static void texturedCrack(VertexConsumer crack, PoseStack pose, Crack line, double age) {
        double alpha = ease((age - line.onset) / 3) * (1 - ease((age - 15) / 21));
        if (alpha <= 0) return;
        Vec3 a = line.a, b = line.b, delta = b.subtract(a);
        Vec3 side = new Vec3(-delta.z, 0, delta.x).normalize().scale(line.width);
        CinematicMaterials.quad(crack, pose, a.subtract(side), b.subtract(side), b.add(side), a.add(side),
                new Vec3(0, 1, 0), 0, 1, 0, 1, color(alpha * .91, VIOLET), color(alpha * .92, BLUE), LightTexture.FULL_BRIGHT);
    }

    private static List<Debris> debris(LindverDiveSlamPacket cue, RandomSource random) {
        var result = new ArrayList<Debris>(16);
        for (int i = 0; i < 16; i++) {
            double angle = i * 2.39996, radius = .45 + random.nextDouble() * cue.radius() * .53;
            result.add(new Debris(polar(angle, radius, .13), polar(angle, .043 + random.nextDouble() * .084,
                    .19 + random.nextDouble() * .19), .08 + random.nextDouble() * .13,
                    .16 + random.nextDouble() * .47, i % 3 == 0 ? SILVER_WHITE : VIOLET));
        }
        return result;
    }

    private static void plume(VertexConsumer mist, PoseStack pose, Vec3 eye, double age, double radius) {
        double alpha = (1 - ease(age / 19)) * (.51 + .49 * ease(age / 5));
        for (int i = 0; i < 4; i++) {
            Vec3 at = polar(i * Math.TAU / 4, radius * .19 + age * .029, .24 + i * .22 + age * .088);
            CinematicMaterials.mistCard(mist, pose, at, eye, .46 + age * .043, .49 + age * .057,
                    i * .7 - age * .06, color(alpha * .52, i % 2 == 0 ? VIOLET : BLUE), LightTexture.FULL_BRIGHT);
        }
    }

}
