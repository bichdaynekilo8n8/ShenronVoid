package com.bich.shenron.client.renderer;

import com.bich.shenron.registry.ModParticles;
import com.bich.shenron.world.fracture.abyssal.WRParticles;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Client presentation of the existing guardian casts and hit receipts. */
final class GuardianReferenceVfx {
    private static final ResourceLocation SOUL_BEAM = GuardianModels.id("textures/entity/soul_beam.png");
    private static final ResourceLocation WITHER_LASER = GuardianModels.texture("wither", "wither_laser.png");
    enum Style {
        SCULK(0xc3fff1, 0x29cebb), WITHER(0xfff6ef, 0xb68ac9), DRAGON(0xf0c9ff, 0xb358e5);

        final int light, edge;

        Style(int light, int edge) {
            this.light = light;
            this.edge = edge;
        }
    }

    enum Shape { BEAM, THREAD, BOLT, BLADE, WARNING, WAVE, IMPACT, CORE, TRAIL, CLOUD }

    record Look(Style style, Shape shape) {}

    static Look look(String path) {
        if (path.startsWith("domain/")) {
            var split = path.indexOf('_');
            if (split > 0) {
                var prefix = switch (path.substring(7, split)) {
                    case "abyssal" -> GuardianCombatVfx.ABYSSAL;
                    case "destruction" -> GuardianCombatVfx.DESTRUCTION;
                    case "eternity" -> GuardianCombatVfx.ETERNITY;
                    default -> null;
                };
                var suffix = switch (path.substring(split + 1)) {
                    case "aura" -> "core";
                    case "air" -> "breath";
                    default -> null;
                };
                if (prefix != null && suffix != null) return look(prefix + suffix);
            }
            return null;
        }
        Style style;
        String prefix;
        if (path.startsWith(GuardianCombatVfx.ABYSSAL)) {
            style = Style.SCULK;
            prefix = GuardianCombatVfx.ABYSSAL;
        } else if (path.startsWith(GuardianCombatVfx.DESTRUCTION)) {
            style = Style.WITHER;
            prefix = GuardianCombatVfx.DESTRUCTION;
        } else if (path.startsWith(GuardianCombatVfx.ETERNITY)) {
            style = Style.DRAGON;
            prefix = GuardianCombatVfx.ETERNITY;
        } else return null;
        Shape shape = switch (path.substring(prefix.length())) {
            case "beam" -> Shape.BEAM;
            case "thread" -> Shape.THREAD;
            case "bolt" -> Shape.BOLT;
            case "blade" -> Shape.BLADE;
            case "warning" -> Shape.WARNING;
            case "pressure" -> Shape.WAVE;
            case "rupture" -> Shape.IMPACT;
            case "core" -> Shape.CORE;
            case "trail" -> Shape.TRAIL;
            case "breath", "dissolve", "echo" -> Shape.CLOUD;
            default -> null;
        };
        return shape == null ? null : new Look(style, shape);
    }

    static void render(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        var buffers = mc.renderBuffers().bufferSource();
        var camera = event.getCamera();
        var eye = camera.getPosition();
        var matrix = event.getPoseStack().last().pose();
        var pose = event.getPoseStack().last();
        float partial = CinematicRenderPipeline.context().partialTick();
        var material = GuardianVfxMaterial.LIGHT;
        VertexConsumer vertices = null;
        double time = level.getGameTime() + partial;
        for (var effect : VfxDirector.instances(level)) {
            var state = effect.shared;
            if (state == null || !state.ready || effect.current == null) continue;
            var look = look(effect.key.effect().getPath());
            if (look == null) continue;
            var definition = VfxRegistry.get(effect.key.effect());
            if (definition == null) continue;
            double age = time - effect.start;
            if (age < 0 || !state.continuous() && age >= state.duration(definition)) continue;
            double power = Math.min(1, state.intensity(definition, age) * effect.release(time));
            if (power <= .01) continue;
            double size = state.size(definition.shared());
            var at = effect.previous == null ? effect.current.position()
                    : effect.previous.position().lerp(effect.current.position(), partial);
            var end = state.previousEnd.lerp(state.end, partial);
            var bounds = new AABB(at, end).inflate(size + 1);
            if (bounds.distanceToSqr(eye) > 128 * 128
                    || event.getFrustum() != null && !event.getFrustum().isVisible(bounds)) continue;
            if (vertices == null) vertices = buffers.getBuffer(material);
            boolean detail = !GuardianCombatVfx.low() && at.distanceToSqr(eye) < 56 * 56;
            double progress = state.progress(definition, age);
            draw(vertices, matrix, camera, look, at.subtract(eye), end.subtract(eye), size, power, progress,
                    time, effect.seed, detail);
            if (look.shape() != Shape.BEAM || look.style() == Style.DRAGON) continue;
            var texture = look.style() == Style.SCULK ? SOUL_BEAM : WITHER_LASER;
            var beam = CinematicMaterials.glow(texture);
            buffers.endBatch(material);
            vertices = null;
            texturedRay(buffers.getBuffer(beam), pose, at.subtract(eye), end.subtract(eye), size, power, time,
                    look.style());
            buffers.endBatch(beam);
        }
        if (vertices != null) buffers.endBatch(material);
    }

    private static void texturedRay(VertexConsumer out, com.mojang.blaze3d.vertex.PoseStack.Pose pose,
                                    Vec3 from, Vec3 to, double radius, double power, double tick, Style style) {
        var forward = to.subtract(from).normalize();
        if (forward.lengthSqr() < .001) return;
        var up = Math.abs(forward.y) > .96 ? new Vec3(1, 0, 0) : SkillMeshes.UP;
        var across = forward.cross(up).normalize();
        up = across.cross(forward);
        double turn = style == Style.WITHER ? tick * .15 : 0;
        for (int side = 0; side < 2; side++) {
            double angle = turn + side * Math.PI * .5;
            var edge = across.scale(Math.cos(angle)).add(up.scale(Math.sin(angle))).scale(radius * .65);
            int tint = color(0xffffff, power * (style == Style.SCULK ? .79 : .72));
            var a = from.subtract(edge);
            var b = from.add(edge);
            var c = to.add(edge);
            var d = to.subtract(edge);
            texturedVertex(out, pose, a, 0, 0, tint);
            texturedVertex(out, pose, b, 0, 1, tint);
            texturedVertex(out, pose, c, 1, 1, tint);
            texturedVertex(out, pose, d, 1, 0, tint);
        }
    }

    private static void texturedVertex(VertexConsumer out, com.mojang.blaze3d.vertex.PoseStack.Pose pose,
                                       Vec3 point, float u, float v, int tint) {
        out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z).setColor(tint).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(CinematicMaterials.emissiveLight())
                .setNormal(pose, 0, 1, 0);
    }

    private static void draw(VertexConsumer out, Matrix4f matrix, Camera camera, Look look, Vec3 at, Vec3 end,
                             double size, double power, double progress, double time, long seed, boolean detail) {
        var style = look.style();
        switch (look.shape()) {
            case BEAM, THREAD, BLADE, BOLT ->
                    ray(out, matrix, look, at, end, size, power, time, seed, detail);
            case WARNING -> circle(out, matrix, at, size, size * .021 + .027, style, power, time, false, detail);
            case WAVE -> circle(out, matrix, at, size * (.12 + .88 * SharedVfx.Easing.EASE_OUT.apply(progress)),
                    .07 + size * .018, style, power * (1 - .72 * progress), time, true, detail);
            case IMPACT -> {
                double fade = 1 - SharedVfx.Easing.EASE_OUT.apply(progress);
                flare(out, matrix, camera, at, size * (.24 + progress), style, power * fade, time);
                if (style == Style.DRAGON)
                    dragonFragments(out, matrix, at, size, power * (1 - progress), progress, seed, detail);
                else
                    circle(out, matrix, at, size * (.26 + .74 * progress), .09, style, power * fade, time, true, detail);
            }
            case CORE -> flare(out, matrix, camera, at, size, style, power, time);
            case TRAIL -> { } // The tick-owned particles follow the projectile at its sampled position.
            case CLOUD -> {
                if (style == Style.WITHER)
                    flare(out, matrix, camera, at, size * .76, style, power * .24, time);
            }
        }
    }

    private static void dragonFragments(VertexConsumer out, Matrix4f matrix, Vec3 at, double size, double power,
                                        double progress, long seed, boolean detail) {
        var random = RandomSource.create(seed);
        int count = detail ? 16 : 7;
        for (int i = 0; i < count; i++) {
            double angle = Math.TAU * (i + random.nextDouble()) / count;
            var outward = new Vec3(Math.cos(angle), .18 + random.nextDouble() * .82, Math.sin(angle));
            double radius = size * (.11 + .89 * progress) * (.52 + .75 * random.nextDouble());
            var head = at.add(outward.scale(radius));
            var tail = head.subtract(outward.scale(size * (.1 + .21 * (1 - progress))));
            var cross = outward.cross(SkillMeshes.UP).normalize();
            stripe(out, matrix, tail, head, cross, size * .052, Style.DRAGON.edge, power * .68);
            stripe(out, matrix, tail, head, outward.cross(cross).normalize(), size * .018, Style.DRAGON.light, power);
        }
    }

    private static void ray(VertexConsumer out, Matrix4f matrix, Look look, Vec3 from, Vec3 to,
                            double size, double power, double time, long seed, boolean detail) {
        var axis = to.subtract(from);
        double length = axis.length();
        if (length < .05) return;
        var forward = axis.scale(1 / length);
        var side = forward.cross(Math.abs(forward.y) > .96 ? new Vec3(1, 0, 0) : SkillMeshes.UP).normalize();
        var up = forward.cross(side);
        var style = look.style();
        if (look.shape() == Shape.BOLT) {
            Vec3 last = from;
            var random = RandomSource.create(seed ^ (long)(time / 2));
            int pieces = detail ? 11 : 6;
            for (int i = 1; i <= pieces; i++) {
                double f = (double)i / pieces;
                double spread = Math.sin(f * Math.PI) * Math.min(1.5, length * .14);
                var next = from.lerp(to, f).add(side.scale(spread * (random.nextDouble() - .5)))
                        .add(up.scale(spread * (random.nextDouble() - .5)));
                stripe(out, matrix, last, next, side, size * .26, style.light, power);
                stripe(out, matrix, last, next, up, size * .53, style.edge, power * .6);
                last = next;
            }
            return;
        }
        if (look.shape() == Shape.BLADE) {
            stripe(out, matrix, from, to, side, size, style.edge, power * .76);
            stripe(out, matrix, from, to, up, size * .18, style.light, power);
            return;
        }
        if (style == Style.WITHER && look.shape() == Shape.BEAM) {
            // Square white core and scrolling cage from the reference's beacon-style laser.
            double roll = time * .14;
            for (int i = 0; i < 4; i++) {
                double angle = roll + Math.PI * i * .5;
                var corner = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                var other = side.scale(-Math.sin(angle)).add(up.scale(Math.cos(angle)));
                var a = corner.scale(size * .56);
                var b = other.scale(size * .56);
                int tint = color(i % 2 == 0 ? style.light : style.edge, power * .70);
                quad(out, matrix, from.add(a), from.add(b), to.add(b), to.add(a), tint, tint, tint, tint);
                stripe(out, matrix, from, to, corner, size * .84, style.edge, power * .31);
            }
        } else {
            stripe(out, matrix, from, to, side, size * .8, style.edge, power * .59);
            stripe(out, matrix, from, to, up, size * .8, style.edge, power * .51);
        }
        stripe(out, matrix, from, to, side, size * .22, style.light, power);
        stripe(out, matrix, from, to, up, size * .22, style.light, power);
        if (!detail || look.shape() == Shape.THREAD) return;
        int bands = Math.clamp((int)(length / 2), 3, 14);
        for (int i = 0; i < bands; i++) {
            double f = (i + (time * .12 % 1)) / bands;
            var center = from.lerp(to, f);
            double breadth = size * (.6 + .4 * Math.sin(f * Math.PI));
            Vec3 across = style == Style.SCULK ? side : side.add(up.scale(Math.cos(time * .16 + i))).normalize();
            stripe(out, matrix, center.subtract(across.scale(breadth)), center.add(across.scale(breadth)),
                    forward, size * .09, style.light, power * .57);
        }
    }

    private static void circle(VertexConsumer out, Matrix4f matrix, Vec3 at, double radius, double width,
                               Style style, double power, double time, boolean pulse, boolean detail) {
        int count = detail ? 40 : 24;
        for (int i = 0; i < count; i++) {
            double a = Math.TAU * i / count;
            double b = Math.TAU * (i + 1) / count;
            var inner = at.add(Math.cos(a) * radius, .02, Math.sin(a) * radius);
            var outer = at.add(Math.cos(b) * radius, .02, Math.sin(b) * radius);
            double flicker = pulse ? .68 + .32 * Math.sin(a * 9 - time * .24) : .9;
            var across = new Vec3(Math.cos((a+b)*.5), pulse ? .4 : 0, Math.sin((a+b)*.5));
            stripe(out, matrix, inner, outer, across, width * 2, style.edge, power * flicker * .73);
            stripe(out, matrix, inner, outer, across, width * .48, style.light, power * flicker);
        }
    }

    private static void flare(VertexConsumer out, Matrix4f matrix, Camera camera, Vec3 at,
                              double size, Style style, double power, double time) {
        var right = new Vec3(camera.getLeftVector());
        var up = new Vec3(camera.getUpVector());
        double pulse = .84 + .16 * Math.sin(time * .26);
        stripe(out, matrix, at.subtract(up.scale(size)), at.add(up.scale(size)), right,
                size * pulse * .63, style.edge, power * .52);
        stripe(out, matrix, at.subtract(up.scale(size * .51)), at.add(up.scale(size * .51)), right,
                size * (style == Style.DRAGON ? .17 : .32), style.light, power * .85);
        if (style == Style.WITHER)
            stripe(out, matrix, at.subtract(right.scale(size * 1.2)), at.add(right.scale(size * 1.2)),
                    up, size * .16, style.light, power * .75);
    }

    private static void stripe(VertexConsumer out, Matrix4f matrix, Vec3 from, Vec3 to, Vec3 across,
                               double width, int rgb, double opacity) {
        var side = across.scale(width);
        int center = color(rgb, opacity);
        quad(out, matrix, from.subtract(side), to.subtract(side), to, from, rgb, rgb, center, center);
        quad(out, matrix, from, to, to.add(side), from.add(side), center, center, rgb, rgb);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int ac, int bc, int cc, int dc) {
        out.addVertex(m, (float)a.x, (float)a.y, (float)a.z).setColor(ac);
        out.addVertex(m, (float)b.x, (float)b.y, (float)b.z).setColor(bc);
        out.addVertex(m, (float)c.x, (float)c.y, (float)c.z).setColor(cc);
        out.addVertex(m, (float)d.x, (float)d.y, (float)d.z).setColor(dc);
    }

    private static int color(int rgb, double alpha) {
        return (int)(255 * Math.clamp(alpha, 0, 1)) << 24 | rgb;
    }

    static void particles(ClientLevel level, Look look, Vec3 at, double size, double power, long tick,
                          long seed, boolean openingBurst, boolean awakening) {
        var block = BlockPos.containing(at);
        if (power < .035 || !level.getChunkSource().hasChunk(block.getX() >> 4, block.getZ() >> 4)) return;
        boolean burst = openingBurst && (look.shape() == Shape.IMPACT || look.shape() == Shape.WAVE
                || look.shape() == Shape.CLOUD || look.shape() == Shape.BOLT);
        boolean track = look.shape() == Shape.TRAIL || look.shape() == Shape.CLOUD || look.shape() == Shape.CORE;
        if (!burst && (!track || !awakening && Math.floorMod(tick + seed, look.shape() == Shape.TRAIL ? 3 : 8) != 0)) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (at.distanceToSqr(camera) > 72 * 72) return;
        int count = ShenronVisualBudget.reserveParticles(level, burst ? (GuardianCombatVfx.low() ? 7 : 18) : 2, burst);
        var random = RandomSource.create(seed ^ tick);
        double spread = Math.clamp(size * .43, .08, 4);
        for (int i = 0; i < count; i++) {
            double a = random.nextDouble() * Math.TAU;
            double speed = burst ? .16 + random.nextDouble() * .27 : .05;
            double radius = spread * random.nextDouble();
            double dx = Math.cos(a), dz = Math.sin(a);
            var point = at.add(dx * radius, random.nextDouble() * spread * .42, dz * radius);
            switch (look.style()) {
                case SCULK -> level.addParticle(WRParticles.SOUL_WISP.get(), point.x, point.y, point.z,
                        dx * speed, .035 + speed * .32, dz * speed);
                case WITHER -> {
                    if (i == 0 && (burst || look.shape() == Shape.CLOUD && (tick + seed & 31) < 5))
                        level.addParticle(ModParticles.WITHER_SMOKE.get(), point.x, point.y, point.z, 0, .065, 0);
                    else if (look.shape() == Shape.CORE)
                        level.addParticle(ModParticles.WITHER_ABSORB.get(), point.x, point.y, point.z,
                                -dx * radius * .18, (at.y-point.y)*.18, -dz * radius * .18);
                    else level.addParticle(i % 3 == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.SMOKE,
                            point.x, point.y, point.z, dx * speed, speed * .54, dz * speed);
                }
                case DRAGON -> level.addParticle(i % 4 == 0 ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.DRAGON_BREATH,
                        point.x, point.y, point.z, dx * speed, speed * (.7 + random.nextDouble()), dz * speed);
            }
        }
    }

    private GuardianReferenceVfx() {}
}
