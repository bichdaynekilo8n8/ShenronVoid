package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverShadowChainPacket;
import com.bich.shenron.combat.LindverShadowChainPacket.Cue;
import com.bich.shenron.combat.LindverShadowChainPacket.Ray;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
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
import org.joml.Quaternionf;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Links and release effects are drawn from the five native strikes without controlling the victim. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverShadowChainRenderer {
    private static final int VOID = 0x230d36, AMETHYST = 0xa949e6, EDGE = 0xcf92ff, SILVER_EDGE = 0xf4d7ff;
    private static final int MAX_CASTS = 16;
    private static final int BREAK_TICKS = 9;
    private static final Map<Integer, Hand> HANDS = new LinkedHashMap<>();
    private static final LinkedHashMap<Key, Cast> CASTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Key(int owner, int cast) {}
    private record Hand(Vec3 point, long tick) {}
    private record Frame(LindverShadowChainPacket packet, long tick, AABB bounds) {}
    private static final class Cast {
        private Frame summon, dash, resolve, end, blades;

        boolean live(long now) {
            return age(summon, now) < 10 || age(dash, now) < 19 || age(resolve, now) < BREAK_TICKS
                    || age(end, now) < BREAK_TICKS || age(blades, now) < 2;
        }
    }

    private LindverShadowChainRenderer() {}

    static void hand(int shade, Vec3 point) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world != null && point.lengthSqr() < 2.0e15) HANDS.put(shade, new Hand(point, world.getGameTime()));
    }

    @SubscribeEvent
    public static void cue(LindverShadowChainPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        var packet = event.packet;
        var key = new Key(packet.owner(), packet.cast());
        Cast cast = CASTS.get(key);
        if (cast == null) {
            if (packet.cue() == Cue.END) return;
            if (CASTS.size() >= MAX_CASTS) CASTS.pollFirstEntry();
            cast = new Cast();
            CASTS.put(key, cast);
        }
        AABB bounds = new AABB(packet.center(), packet.center());
        for (Ray ray : packet.rays()) bounds = bounds.minmax(new AABB(ray.from(), ray.to()));
        var frame = new Frame(packet, level.getGameTime(), bounds.inflate(2.8));
        switch (packet.cue()) {
            case SUMMON -> cast.summon = frame;
            case DASH -> { cast.dash = frame; cast.resolve = null; }
            case RESOLVE -> {
                cast.resolve = frame;
                long now = frame.tick();
                int slot = 0;
                for (Ray ray : packet.rays()) {
                    var point = ray.from().lerp(ray.to(), .5);
                    if (LindverRenderer.standalone(level, packet.owner())) {
                BossCombatVfx.impact(level, BossCombatVfx.owner(level, packet.owner()),
                            packet.cast() ^ (long) packet.beat() << 43 ^ slot++,
                            now, point, new Vec3(0, 1, 0), false, packet.beat() == 5 ? 1.05 : .61,
                            packet.beat() == 5 ? 1.5 : .9, SharedVfx.Profile.SHADOW);
            }
                }
            }
            case END -> cast.end = frame;
            case BLADES -> cast.blades = frame;
        }
    }

    private static void reset(ClientLevel world) {
        if (world == level) return;
        level = world;
        CASTS.clear();
        HANDS.clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        CASTS.values().removeIf(cast -> !cast.live(now));
        HANDS.values().removeIf(hand -> now - hand.tick > 1);
    }

    private static double age(Frame frame, double now) {
        return frame == null ? Double.POSITIVE_INFINITY : Math.max(0, now - frame.tick);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level != Minecraft.getInstance().level
                || CASTS.isEmpty()) return;
        var camera = event.getCamera().getPosition();
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var stack = new PoseStack();
        stack.mulPose(event.getModelViewMatrix());
        var out = buffers.getBuffer(SILVER);
        for (Cast cast : CASTS.values()) {
            if (visible(cast.summon, event, 10, now) && cast.end == null) {
                Hand hand = HANDS.get(cast.summon.packet.owner());
                Vec3 at = cast.summon.packet.center();
                if (hand != null && hand.point.distanceToSqr(at) < 4) at = hand.point;
                double elapsed = age(cast.summon, now), fade = 1 - elapsed / 10;
                Vec3 local = at.subtract(camera);
                seal(out, stack, local, .72, elapsed, fade);
                boundedBolt(out, stack, local.add(0, .72, 0), local.add(.42, .06, .15),
                        (int) (elapsed * 2), 5, .018, .18, color(fade, EDGE));
            }
            if (visible(cast.dash, event, 19, now))
                lanes(out, stack, cast, now, camera);
            if (cast.end == null && visible(cast.resolve, event, BREAK_TICKS, now)) {
                for (Ray body : cast.resolve.packet.rays())
                    impact(out, stack, new Ray(body.from().subtract(camera), body.to().subtract(camera), 0),
                            age(cast.resolve, now), cast.resolve.packet.beat() == 5);
            }
            if (visible(cast.blades, event, 2, now)) {
                double elapsed = age(cast.blades, now);
                for (Ray ray : cast.blades.packet.rays()) blade(out, stack, ray, elapsed, camera);
            }
        }
        buffers.endBatch(SILVER);
    }

    private static boolean visible(Frame frame, RenderLevelStageEvent event, int duration, double now) {
        return age(frame, now) < duration && frame.bounds.distanceToSqr(event.getCamera().getPosition())
                <= LindverShadowChainPacket.RANGE * LindverShadowChainPacket.RANGE
                && event.getFrustum().isVisible(frame.bounds);
    }

    private static void lanes(VertexConsumer out, PoseStack stack, Cast cast, double now, Vec3 camera) {
        var dash = cast.dash.packet;
        int beat = dash.beat();
        double time = age(cast.dash, now);
        double flight = (LindverEarlySkillRules.stageHit(beat) - LindverEarlySkillRules.stageSpawn(beat))
                / Math.max(1, dash.rate());
        double release = Math.min(age(cast.resolve, now), age(cast.end, now));
        if (cast.resolve == null && cast.end == null) release = Math.max(0, time - flight - 2);
        double alpha = clamp(1 - release / BREAK_TICKS);
        if (alpha <= 0) return;
        double arrive = cast.resolve != null ? 1 : clamp(time / Math.max(1, flight));
        for (Ray ray : dash.rays()) {
            Vec3 head = ray.from().lerp(ray.to(), arrive);
            if (cast.resolve == null && cast.end == null && arrive < 1) {
                Hand hand = HANDS.get(ray.shade());
                if (hand != null && hand.point.distanceToSqr(head) < 2.6) head = hand.point;
            }
            Vec3 stop = clip(ray.from(), head);
            double distance = stop.distanceTo(ray.from());
            boolean near = camera.distanceToSqr(stop) < 32 * 32;
            Vec3 start = ray.from().subtract(camera);
            seal(out, stack, start, beat == 5 ? .76 : .55, time, alpha * .73);
            if (distance < .58) continue;
            double slack = (1 - arrive * .68) * (1 + .14 * Math.sin(time * .9 - ray.shade()));
            Vec3 sag = new Vec3(0, -Math.min(.34, distance * .053) * slack, 0);
            Vec3 midpoint = path(ray.from(), stop, sag, .5);
            if (clip(ray.from(), midpoint).distanceToSqr(midpoint) > .002
                    || clip(midpoint, stop).distanceToSqr(stop) > .002) sag = Vec3.ZERO;
            Vec3 end = stop.subtract(camera);
            int links = Math.min(38, Math.max(1, (int) Math.ceil((distance - .58) / (near ? .44 : .58)) + 1));
            double padding = .29 / distance;
            for (int i = 0; i < links; i++) {
                double u = links == 1 ? .5 : padding + (1 - 2 * padding) * i / (links - 1);
                Vec3 point = path(start, end, sag, u);
                Vec3 tangent = path(start, end, sag, Math.min(1, u + .04))
                        .subtract(path(start, end, sag, Math.max(0, u - .04))).normalize();
                double flash = Math.pow(.5 + .5 * Math.sin(time * 1.3 - u * distance * 2.6), 5);
                if (release > 0) {
                    if (release > 1 + (i % 4) * .82) {
                        if (i % 2 == 0) shard(out, stack, point, tangent, i, release, alpha);
                        continue;
                    }
                    point = point.add(tangent.scale(Math.sin(i * 1.8) * release * .045));
                }
                link(out, stack, point, tangent, i * Math.PI / 2 + .33 + .17 * Math.sin(time + i),
                        alpha, flash, near ? 9 : 6);
            }
            if (near && release < 2 && time > .8) {
                Vec3 a = path(start, end, sag, .78);
                boundedBolt(out, stack, a, end, ray.shade() + (int) (time * 2), 5,
                        .021, .13, color(alpha * .67, EDGE));
            }
        }
    }

    private static Vec3 clip(Vec3 from, Vec3 to) {
        if (!level.hasChunkAt(BlockPos.containing(from)) || !level.hasChunkAt(BlockPos.containing(to))) return from;
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation().lerp(from, .012);
    }

    private static Vec3 path(Vec3 a, Vec3 b, Vec3 sag, double u) {
        return a.lerp(b, u).add(sag.scale(Math.sin(Math.PI * u)));
    }

    static void link(VertexConsumer out, PoseStack stack, Vec3 center, Vec3 tangent,
                             double roll, double fade, double pulse, int count) {
        Vec3 up = tangent.cross(Math.abs(tangent.y) < .89 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 cross = tangent.cross(up);
        Vec3 side = up.scale(Math.cos(roll)).add(cross.scale(Math.sin(roll)));
        Vec3 depth = tangent.cross(side).scale(.036);
        int bright = color(fade * .94, pulse > .62 ? SILVER_EDGE : AMETHYST);
        int dark = color(fade * .90, 0x4c2165);
        for (int i = 0; i < count; i++) {
            double a = i * Math.TAU / count, b = (i + 1.0) * Math.TAU / count;
            Vec3 outerA = bead(center, tangent, side, a, .292, .149);
            Vec3 outerB = bead(center, tangent, side, b, .292, .149);
            Vec3 innerA = bead(center, tangent, side, a, .223, .087);
            Vec3 innerB = bead(center, tangent, side, b, .223, .087);
            quad(out, stack, outerA.add(depth), outerB.add(depth), innerB.add(depth), innerA.add(depth), bright);
            quad(out, stack, outerA.subtract(depth), outerB.subtract(depth), innerB.subtract(depth), innerA.subtract(depth), bright);
            quad(out, stack, outerA.add(depth), outerA.subtract(depth), outerB.subtract(depth), outerB.add(depth), dark);
        }
    }

    private static Vec3 bead(Vec3 c, Vec3 along, Vec3 side, double a, double r, double w) {
        return c.add(along.scale(Math.cos(a) * r)).add(side.scale(Math.sin(a) * w));
    }

    private static void impact(VertexConsumer out, PoseStack stack, Ray body, double age, boolean finisher) {
        Vec3 center = body.from().lerp(body.to(), .5);
        double radius = Math.clamp((body.to().x - body.from().x) * .67, .48, 1.75);
        double fade = clamp(1 - age / BREAK_TICKS);
        double recoil = 1 + age * (finisher ? .16 : .07);
        for (int band = 0; band < 3; band++) {
            Vec3 at = center.add(0, (band - 1) * Math.min(.51, (body.to().y - body.from().y) * .23), 0);
            seal(out, stack, at, radius * recoil, age + band * 3, fade * (band == 1 ? 1 : .72));
            if (age < 3.5) for (int i = 0; i < 10; i++) {
                double turn = i * Math.TAU / 10 + band * .30 + age * .20;
                Vec3 arm = new Vec3(Math.cos(turn), 0, Math.sin(turn));
                link(out, stack, at.add(arm.scale(radius * recoil)),
                        new Vec3(-arm.z, 0, arm.x), i * Math.PI / 2, fade, .74, 7);
            }
        }
        for (int i = 0; i < (finisher ? 13 : 8); i++) {
            double theta = i * 2.39996;
            Vec3 outward = new Vec3(Math.cos(theta), -.22 + (i % 5) * .18, Math.sin(theta));
            shard(out, stack, center.add(outward.scale(radius * .7)), outward, i, age + 2, fade);
            if (age < 5 && i % 2 == 0)
                boundedBolt(out, stack, center, center.add(outward.scale(radius + age * .19)), i + (long)(age * 2),
                        5, .024, .16, color(fade, EDGE));
        }
    }

    private static void seal(VertexConsumer out, PoseStack stack, Vec3 at, double radius, double age, double fade) {
        stack.pushPose();
        stack.translate(at.x, at.y, at.z);
        ring(out, stack, radius, .038, 24, 0, color(fade * .91, EDGE));
        ring(out, stack, radius * .79, .031, 18, .14 * age, color(fade, AMETHYST));
        for (int i = 0; i < 6; i++) {
            double a = i * Math.TAU / 6 + age * .12;
            Vec3 p = new Vec3(Math.cos(a) * radius, 0, Math.sin(a) * radius);
            Vec3 v = p.scale(.71);
            line(out, stack, p, v, .032, color(fade, SILVER_EDGE));
            Vec3 w = p.scale(.85).yRot(.30F).add(0, .08 + .14 * Math.sin(age * .55 + i), 0);
            tri(out, stack, v, w, p.yRot(.37F), color(fade * .61, VOID));
            if (age < 10) {
                Vec3 plume = v.yRot((float) (age * .18))
                        .add(0, .18 + age * (.046 + i % 3 * .017), 0);
                Vec3 curl = new Vec3(-p.z, .24, p.x).scale(.38);
                tri(out, stack, v.subtract(curl.scale(.45)), plume, plume.add(curl),
                        color(fade * .32, 0x432058));
            }
        }
        stack.popPose();
    }

    private static void shard(VertexConsumer out, PoseStack stack, Vec3 start, Vec3 tangent,
                              int seed, double age, double fade) {
        Vec3 side = tangent.cross(Math.abs(tangent.y) < .89 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 center = start.add(tangent.scale(age * (.10 + seed % 3 * .021)))
                .add(side.scale(Math.sin(seed * 3.15) * age * .09)).add(0, .13 * age - .014 * age * age, 0);
        tri(out, stack, center.add(side.scale(.12)), center.subtract(side.scale(.09)),
                center.add(tangent.scale(.25)).add(0, .09, 0), color(fade, seed % 3 == 0 ? SILVER_EDGE : AMETHYST));
    }

    private static void blade(VertexConsumer out, PoseStack stack, Ray ray, double age, Vec3 camera) {
        Vec3 delta = ray.to().subtract(ray.from());
        if (delta.lengthSqr() < .001) return;
        Vec3 direction = delta.normalize();
        Vec3 head = ray.from().lerp(ray.to(), clamp(age)).subtract(camera);
        stack.pushPose();
        stack.translate(head.x, head.y, head.z);
        stack.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float) direction.x, (float) direction.y, (float) direction.z));
        int steps = InheritedSlashMesh.SEGMENTS;
        Vec3 previous = null, oldRoot = null;
        double fade = clamp(2 - age);
        for (int i = 0; i <= steps; i += 2) {
            double x = InheritedSlashMesh.coordinate(i, 0, 0);
            double bend = InheritedSlashMesh.coordinate(i, 2, 1);
            Vec3 front = new Vec3(x * .97, x * .27, -Math.max(0, bend + .28) * 1.27);
            Vec3 root = front.add(0, -.075, -.36 * InheritedSlashMesh.opacity(i));
            if (previous != null) {
                quad(out, stack, previous, front, root, oldRoot, color(fade * .72, AMETHYST));
                line(out, stack, previous, front, .027, color(fade, SILVER_EDGE));
            }
            previous = front;
            oldRoot = root;
        }
        stack.popPose();
    }

    private static void quad(VertexConsumer out, PoseStack stack, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int tint) {
        tri(out, stack, a, b, c, tint);
        tri(out, stack, c, d, a, tint);
    }

    private static double clamp(double value) { return Math.clamp(value, 0, 1); }
}
