package com.bich.shenron.client.renderer;

import com.bich.shenron.registry.ModParticles;
import com.bich.shenron.world.fracture.abyssal.WRParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashSet;

/** Client presentation of the existing guardian casts and hit receipts. */
final class GuardianReferenceVfx {
    enum Style { SCULK, WITHER, DRAGON }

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
        var buffers = CinematicMaterials.SHEETS;
        var camera = event.getCamera();
        var eye = camera.getPosition();
        var pose = event.getPoseStack().last();
        float partial = CinematicRenderPipeline.context().partialTick();
        var used = new LinkedHashSet<RenderType>();
        double time = level.getGameTime() + partial;
        for (var effect : VfxDirector.instances(level)) {
            var state = effect.shared;
            if (state == null || !state.ready || effect.current == null) continue;
            var look = look(effect.key.effect().getPath());
            if (look == null || look.shape() == Shape.TRAIL) continue;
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
            var material = GuardianVfxMaterial.type(look);
            used.add(material);
            double progress = state.progress(definition, age);
            draw(buffers.getBuffer(material), pose, camera, look, at.subtract(eye), end.subtract(eye), size,
                    power, progress, time);
            if (look.style() == Style.DRAGON && look.shape() == Shape.IMPACT) {
                var fragment = GuardianVfxMaterial.DRAGON_FRAGMENT;
                used.add(fragment);
                boolean detail = !GuardianCombatVfx.low() && at.distanceToSqr(eye) < 56 * 56;
                dragonFragments(buffers.getBuffer(fragment), pose, at.subtract(eye), size,
                        power * (1 - progress), progress, effect.seed, detail);
            }
        }
        used.forEach(buffers::endBatch);
    }

    private static void draw(VertexConsumer out, PoseStack.Pose pose, Camera camera, Look look,
                             Vec3 at, Vec3 end, double size, double power, double progress, double time) {
        switch (look.shape()) {
            case BEAM, THREAD, BLADE, BOLT -> ray(out, pose, look, at, end, size, power, time);
            case WARNING -> ground(out, pose, at, size, time * .006, power);
            case WAVE -> ground(out, pose, at, size * (.12 + .88 * SharedVfx.Easing.EASE_OUT.apply(progress)),
                    time * .009, power * (1 - .72 * progress));
            case IMPACT -> {
                double fade = 1 - SharedVfx.Easing.EASE_OUT.apply(progress);
                billboard(out, pose, camera, at, size * (.24 + progress), time * .02, power * fade);
            }
            case CORE -> billboard(out, pose, camera, at, size * (.94 + .06 * Math.sin(time * .26)), time * .024, power);
            case CLOUD -> billboard(out, pose, camera, at, size * (.76 + .28 * progress), time * .008, power * .56);
            case TRAIL -> { } // The tick-owned particles follow the projectile at its sampled position.
        }
    }

    private static void dragonFragments(VertexConsumer out, PoseStack.Pose pose, Vec3 at, double size,
                                        double alpha, double progress, long seed, boolean detail) {
        var random = RandomSource.create(seed);
        int count = detail ? 16 : 7;
        for (int i = 0; i < count; i++) {
            double angle = Math.TAU * (i + random.nextDouble()) / count;
            var outward = new Vec3(Math.cos(angle), .18 + random.nextDouble() * .82, Math.sin(angle));
            double radius = size * (.11 + .89 * progress) * (.52 + .75 * random.nextDouble());
            var head = at.add(outward.scale(radius));
            var tail = head.subtract(outward.scale(size * (.1 + .21 * (1 - progress))));
            var cross = outward.cross(SkillMeshes.UP).normalize().scale(size * .07);
            quad(out, pose, tail.subtract(cross), tail.add(cross), head.add(cross), head.subtract(cross), alpha);
        }
    }

    private static void ray(VertexConsumer out, PoseStack.Pose pose, Look look, Vec3 from, Vec3 to,
                            double radius, double power, double time) {
        var axis = to.subtract(from);
        if (axis.lengthSqr() < .0025) return;
        var forward = axis.normalize();
        var across = forward.cross(Math.abs(forward.y) > .96 ? new Vec3(1, 0, 0) : SkillMeshes.UP).normalize();
        var up = across.cross(forward);
        double roll = look.style() == Style.WITHER ? time * .14 : 0;
        double width = radius * switch (look.shape()) {
            case BEAM -> .86;
            case BOLT -> 1.15;
            case BLADE -> 1.05;
            default -> .67;
        };
        for (int side = 0; side < 2; side++) {
            double angle = roll + side * Math.PI / 2;
            var edge = across.scale(Math.cos(angle) * width).add(up.scale(Math.sin(angle) * width));
            quad(out, pose, from.subtract(edge), from.add(edge), to.add(edge), to.subtract(edge),
                    side == 0 ? power : power * .72);
        }
    }

    private static void ground(VertexConsumer out, PoseStack.Pose pose, Vec3 at, double radius,
                               double turn, double alpha) {
        // The engraved rim sits inside its alpha margin. Match its visible radius to the hit warning.
        radius /= .85;
        var across = new Vec3(Math.cos(turn), 0, Math.sin(turn)).scale(radius);
        var away = new Vec3(-across.z, 0, across.x);
        plane(out, pose, at.add(0, .025, 0), across, away, alpha);
    }

    private static void billboard(VertexConsumer out, PoseStack.Pose pose, Camera camera, Vec3 at,
                                  double radius, double turn, double alpha) {
        var right = new Vec3(camera.getLeftVector());
        var up = new Vec3(camera.getUpVector());
        double c = Math.cos(turn) * radius, s = Math.sin(turn) * radius;
        plane(out, pose, at, right.scale(c).add(up.scale(s)), up.scale(c).subtract(right.scale(s)), alpha);
    }

    private static void plane(VertexConsumer out, PoseStack.Pose pose, Vec3 center, Vec3 across, Vec3 up, double alpha) {
        var left = center.subtract(across);
        var right = center.add(across);
        quad(out, pose, left.add(up), left.subtract(up), right.subtract(up), right.add(up), alpha);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double alpha) {
        int tint = (int) (255 * Math.clamp(alpha, 0, 1)) << 24 | 0xffffff;
        vertex(out, pose, a, 0, 0, tint);
        vertex(out, pose, b, 0, 1, tint);
        vertex(out, pose, c, 1, 1, tint);
        vertex(out, pose, d, 1, 0, tint);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 point, float u, float v, int tint) {
        out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z).setColor(tint).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(CinematicMaterials.emissiveLight())
                .setNormal(pose, 0, 1, 0);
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
