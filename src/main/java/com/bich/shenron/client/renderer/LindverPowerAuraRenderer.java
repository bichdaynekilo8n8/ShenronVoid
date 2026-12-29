package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModParticles;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.temporal.TemporalEntityTime;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.combat.LindverPowerBuffSystem.AURA_BURST_TICK;
import static com.bich.shenron.combat.LindverPowerBuffSystem.AURA_FADE_TICKS;

/** Power Buff uses depth-tested entity materials, with no shadow or screen-space pass. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverPowerAuraRenderer {
    private static final int INK = 0x241032, DEEP = 0x6131a2, VIOLET = 0xb170ff, GOLD = 0xffc057, CORE = 0xffedbb;
    private static final int MAX_BODIES = 16, WAVE_TICKS = 19;
    private static final double RANGE = 72;
    private static final LinkedHashMap<LindverEntity, Frame> BODIES = new LinkedHashMap<>();
    private static final LinkedHashMap<LindverEntity, Long> SPARKS = new LinkedHashMap<>();

    private record Frame(LindverEntity.PowerAura aura, Vec3 feet, Vec3[] wings, double age, double fade, boolean detail) {}

    private LindverPowerAuraRenderer() { }

    static LindverEntity.PowerAura visibleAura(LindverEntity entity) {
        if (ShaderPackState.shadowPass() || !entity.isAlive() || entity.isInvisible() || BODIES.size() >= MAX_BODIES) return null;
        var aura = entity.powerAura();
        if (aura == null || TemporalEntityTime.time(entity) >= aura.end() + AURA_FADE_TICKS) return null;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return entity.distanceToSqr(camera) <= RANGE * RANGE || aura.wave() != null && aura.wave().distanceToSqr(camera) <= RANGE * RANGE
                ? aura : null;
    }

    static boolean waveVisible(LindverEntity entity, Frustum frustum, double x, double y, double z) {
        if (!entity.isAlive() || entity.isInvisible()) return false;
        var aura = entity.powerAura();
        if (aura == null || aura.wave() == null || TemporalEntityTime.time(entity) - aura.start() >= AURA_BURST_TICK + WAVE_TICKS) return false;
        Vec3 at = aura.wave();
        return at.distanceToSqr(x, y, z) <= RANGE * RANGE && frustum.isVisible(new AABB(at, at).inflate(8, 1, 8));
    }

    static void collect(LindverEntity entity, LindverEntity.PowerAura aura, float partial, Vec3[] wings) {
        double now = TemporalEntityTime.time(entity) + partial * Math.min(1, TemporalDominion.rate(entity));
        if (now < aura.start()) return;
        Vec3 feet = entity.getPosition(partial);
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        BODIES.put(entity, new Frame(aura, feet, wings, now - aura.start(),
                1 - ease(now, aura.end(), aura.end() + AURA_FADE_TICKS),
                !CinematicMaterials.reduced() && feet.distanceToSqr(eye) < 32 * 32));
    }

    @SubscribeEvent public static void beginFrame(RenderFrameEvent.Pre event) {
        BODIES.clear();
        SPARKS.entrySet().removeIf(entry -> {
            var entity = entry.getKey();
            return entity.isRemoved() || entity.level() != Minecraft.getInstance().level
                    || TemporalEntityTime.time(entity) - entry.getValue() >= AURA_BURST_TICK + 5L;
        });
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { BODIES.clear(); SPARKS.clear(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (BODIES.isEmpty() || !CinematicRenderPipeline.translucent(event)) return;
        Vec3 eye = event.getCamera().getPosition();
        var pose = new PoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();

        VertexConsumer sheet = buffers.getBuffer(CinematicMaterials.WAVE);
        for (var frame : BODIES.values()) {
            double wave = waveAge(frame);
            if (wave < 0) continue;
            double u = wave / WAVE_TICKS;
            place(pose, frame.aura.wave(), eye);
            CinematicMaterials.ground(sheet, pose, new Vec3(0, .08, 0), waveRadius(u),
                    color((1 - u) * .65, VIOLET), LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch(CinematicMaterials.WAVE);

        VertexConsumer ribbon = buffers.getBuffer(CinematicMaterials.FLOW);
        for (var entry : BODIES.entrySet()) {
            Frame frame = entry.getValue();
            if (frame.feet.distanceToSqr(eye) > RANGE * RANGE || frame.fade <= 0) continue;
            place(pose, frame.feet, eye);
            Vec3 localEye = eye.subtract(frame.feet);
            streams(ribbon, pose, frame, entry.getKey().getBbHeight(), localEye);
            wings(ribbon, pose, frame, localEye);
            pose.popPose();
        }
        buffers.endBatch(CinematicMaterials.FLOW);

        VertexConsumer mesh = buffers.getBuffer(SILVER);
        for (var entry : BODIES.entrySet()) {
            var body = entry.getKey();
            Frame frame = entry.getValue();
            if (frame.feet.distanceToSqr(eye) <= RANGE * RANGE && frame.fade > 0) {
                place(pose, frame.feet, eye);
                flames(mesh, pose, frame, body.getBbHeight(), body.getId());
                wingCores(mesh, pose, frame, eye.subtract(frame.feet));
                pose.popPose();
            }
            double wave = waveAge(frame);
            if (wave < 0) continue;
            place(pose, frame.aura.wave(), eye);
            wave(mesh, pose, wave / WAVE_TICKS, frame.detail);
            pose.popPose();
            if (wave < 5 && eye.distanceToSqr(frame.aura.wave()) < 32 * 32) sparks(body, frame);
        }
        buffers.endBatch(SILVER);
    }

    private static void sparks(LindverEntity entity, Frame frame) {
        Long last = SPARKS.get(entity);
        if (last != null && last == frame.aura.start()) return;
        if (last == null && SPARKS.size() >= 64) SPARKS.pollFirstEntry();
        SPARKS.put(entity, frame.aura.start());
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        int count = CinematicMaterials.reserveParticles(level, frame.detail ? 10 : 4);
        for (int i = 0; i < count; i++) {
            Vec3 velocity = radial(i * 2.39996, .17 + .025 * (i % 3), .14 + .036 * (i % 4));
            Vec3 at = frame.aura.wave().add(velocity.scale(3.0)).add(0, .51, 0);
            var type = i % 3 == 0 ? ModParticles.SHENRON_SWORD_SPARK.get() : ModParticles.ABYSS_SPARK.get();
            level.addParticle(type, at.x, at.y, at.z, velocity.x, velocity.y, velocity.z);
        }
    }

    private static double waveAge(Frame frame) {
        double tick = frame.age - AURA_BURST_TICK;
        return frame.aura.wave() != null && tick >= 0 && tick < WAVE_TICKS ? tick : -1;
    }

    private static double ease(double value, double start, double end) {
        double t = Math.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double strength(Frame frame) {
        double age = frame.age;
        double flare = age < AURA_BURST_TICK ? .54 + .46 * ease(age, 0, AURA_BURST_TICK) : 1 - .18 * ease(age, 9, 34);
        double pulse = .89 + .11 * Math.sin(age * .24);
        return frame.fade * flare * pulse;
    }

    private static Vec3 radial(double angle, double radius, double y) { return new Vec3(Math.cos(angle) * radius, y, Math.sin(angle) * radius); }

    private static void place(PoseStack pose, Vec3 feet, Vec3 eye) {
        pose.pushPose();
        pose.translate(feet.x - eye.x, feet.y - eye.y, feet.z - eye.z);
    }

    private static void streams(VertexConsumer out, PoseStack pose, Frame frame, double height, Vec3 eye) {
        double age = frame.age, value = strength(frame), charge = 1 - ease(age, 0, AURA_BURST_TICK);
        int strands = frame.detail ? 8 : 4;
        int steps = frame.detail ? 9 : 5;
        for (int i = 0; i < strands; i++) {
            double phase = i * Math.TAU / strands + age * (i % 2 == 0 ? .095 : -.072);
            double rise = (age * .043 + i * .47) % 1;
            double base = height * (.16 + .58 * rise);
            double radius = height * (.36 + charge * .61);
            Vec3 last = radial(phase, radius, base * (1 - charge));
            for (int step = 1; step <= steps; step++) {
                double u = step / (double) steps;
                Vec3 next = radial(phase + u * 1.26, radius * (1 - charge * u * .77) * (1 + .11 * Math.sin(Math.PI * u)),
                        base * (1 - charge) + u * height * (.56 + charge * .15));
                double fade = value * Math.sin(Math.PI * (u - .5 / steps)) * (1 - .56 * rise);
                double width = height * (.10 - .07 * u);
                int tint = i % 3 == 0 ? GOLD : VIOLET;
                CinematicMaterials.ribbon(out, pose, last, next, eye, width, width * .94,
                        (step - 1F) / steps, step / (float) steps, color(fade * .83, tint), color(fade * .91, tint));
                last = next;
            }
        }
    }

    private static void wings(VertexConsumer out, PoseStack pose, Frame frame, Vec3 eye) {
        if (frame.wings == null) return;
        for (int offset = 0; offset <= 5; offset += 5) {
            wingLine(out, pose, frame, eye, offset, offset + 1, 0);
            wingLine(out, pose, frame, eye, offset + 1, offset + 2, 1);
            wingLine(out, pose, frame, eye, offset + 2, offset + 3, 2);
            if (frame.detail) wingLine(out, pose, frame, eye, offset + 1, offset + 4, 1);
        }
    }

    private static void wingLine(VertexConsumer out, PoseStack pose, Frame frame, Vec3 eye, int from, int to, int step) {
        Vec3 a = frame.wings[from], b = frame.wings[to];
        if (a == null || b == null) return;
        Vec3 nudge = eye.subtract(a.lerp(b, .5)).normalize().scale(.045);
        a = a.add(nudge);
        b = b.add(nudge);
        double pulse = .53 + .47 * Math.sin(frame.age * .30 - step * 1.8);
        double light = (pulse * .55 + .34) * strength(frame);
        CinematicMaterials.ribbon(out, pose, a, b, eye, .16, .12, 0, 1, color(light * .84, VIOLET), color(light, VIOLET));
        CinematicMaterials.ribbon(out, pose, a, b, eye, .058, .039, 0, 1, color(light, GOLD), color(light, CORE));
    }

    private static void wingCores(VertexConsumer out, PoseStack pose, Frame frame, Vec3 eye) {
        if (frame.wings == null) return;
        for (int offset = 0; offset <= 5; offset += 5) {
            for (int segment = 0; segment < 3; segment++) {
                Vec3 from = frame.wings[offset + segment], to = frame.wings[offset + segment + 1];
                if (from == null || to == null) continue;
                Vec3 lift = eye.subtract(from.lerp(to, .5)).normalize().scale(.073);
                double phase = (frame.age * .10 + 1 - segment / 3D) % 1;
                Vec3 a = from.lerp(to, Math.max(0, phase - .29)).add(lift);
                Vec3 b = from.lerp(to, Math.min(1, phase + .21)).add(lift);
                double alpha = strength(frame) * (.56 + .44 * Math.sin(phase * Math.PI));
                line(out, pose, a, b, .055, color(alpha * .65, VIOLET));
                line(out, pose, a, b, .029, color(alpha, GOLD));
            }
        }
    }

    private static void flames(VertexConsumer out, PoseStack pose, Frame frame, double height, int seed) {
        double age = frame.age, light = strength(frame), base = height * .43;
        int count = frame.detail ? 9 : 5;
        pose.pushPose();
        pose.translate(0, .085, 0);
        ring(out, pose, base, .072, 32, 0, color(light * .74, DEEP));
        ring(out, pose, base * .86, .047, 24, age * .05, color(light * .99, GOLD));
        for (int i = 0; i < count; i++) {
            double a = i * Math.TAU / count - age * .049;
            double shift = Math.sin(age * .17 + i * 2.5);
            double radius = base * (1 + .10 * shift);
            Vec3 root = radial(a, radius, .01), joint = radial(a + .19, radius * 1.14, height * .38);
            Vec3 tip = radial(a + .55 + shift * .13, radius * .84, height * (.68 + .21 * shift));
            Vec3 side = radial(a + Math.PI / 2, height * .17, 0);
            tri(out, pose, root.add(side), root.subtract(side), joint, color(light * .61, INK));
            tri(out, pose, root.subtract(side), joint, tip, color(light * .40, DEEP));
            tri(out, pose, root.add(side.scale(.44)), joint.add(side.scale(.22)), tip, color(light * .47, VIOLET));
            if (i % 3 == 0) {
                Vec3 ember = joint.lerp(tip, .53).add(side.scale(.13));
                line(out, pose, root.add(0, .20, 0), joint, .042, color(light, GOLD));
                line(out, pose, joint, ember, .028, color(light * .91, CORE));
            }
            if (i % 2 == (int) (age / 4) % 2) {
                Vec3 next = radial(a + .82, radius, height * (.28 + .13 * shift));
                boundedBolt(out, pose, joint, next, seed + i * 31L + (long) (age / 3), 5,
                        .041, .18, color(light * .95, i % 3 == 0 ? CORE : VIOLET));
            }
        }
        pose.popPose();
    }

    private static double waveRadius(double u) { return 1.1 + 5.8 * (1 - (1 - u) * (1 - u)); }

    private static void wave(VertexConsumer out, PoseStack pose, double u, boolean detail) {
        double radius = waveRadius(u), alpha = (1 - u) * (1 - u);
        pose.translate(0, .10, 0);
        ring(out, pose, radius, .13, detail ? 44 : 28, 0, color(alpha * .93, VIOLET));
        ring(out, pose, radius * .82, .070, 28, u * .4, color(alpha, GOLD));
        for (int i = 0; i < (detail ? 16 : 8); i++) {
            double a = i * Math.TAU / (detail ? 16 : 8);
            Vec3 root = radial(a, radius, 0);
            Vec3 tip = radial(a + .035, radius + .32, .16 + u * .48);
            tri(out, pose, root, radial(a + .12, radius, 0), tip, color(alpha * .69, CORE));
        }
    }
}
