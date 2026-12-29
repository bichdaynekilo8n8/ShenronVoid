package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.combat.Phase3BeamPacket.FIRE_TICKS;
import static com.bich.shenron.combat.Phase3BeamPacket.RADIUS;

/** Capped concentric tubes, a scrolling plasma sleeve and bounded contact geometry. */
final class Phase3BeamMesh {
    private static final int VOID = 0x190729;
    private static final int DARK_VIOLET = 0x534565;
    private static final int PLASMA = 0xb65fff;
    private static final int LILAC = 0xe8bdff;
    private static final int WHITE = 0xfff5ff;
    private static final double GOLDEN_ANGLE = 2.3999632297;
    private static final RenderType PLASMA_TYPE = RenderType.entityTranslucentEmissive(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/entity/phase3_beam_plasma.png"), false);

    record Basis(Vec3 forward, Vec3 side, Vec3 up) {
        static Basis from(Vec3 axis) {
            Vec3 reference = Math.abs(axis.y) > 0.96 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 side = axis.cross(reference).normalize();
            return new Basis(axis, side, side.cross(axis));
        }

        Vec3 point(double axial, double radius, double theta) {
            return forward.scale(axial).add(side.scale(radius * Mth.cos((float) theta)))
                    .add(up.scale(radius * Mth.sin((float) theta)));
        }
    }

    private Phase3BeamMesh() {}

    static void charge(VertexConsumer out, PoseStack stack, Basis beam, double length, double time, boolean detailed) {
        double progress = Math.clamp((time + 0.6) / 10, 0, 1);
        double size = 0.12 + 0.28 * progress * progress;
        double pulse = 0.80 + 0.20 * Math.sin(time * 2.2);
        if (length > 0.01) {
            tube(out, stack, beam, length, RADIUS, 12, color(.09 + .10 * progress, PLASMA));
            for (int i = 0; i < 4; i++) {
                double theta = i * Math.PI / 2;
                line(out, stack, beam.point(0, RADIUS, theta), beam.point(length, RADIUS, theta),
                        .017, color(.33 + .24 * progress, LILAC));
            }
            tube(out, stack, beam, length, 0.010 + 0.020 * progress, 5, color(.43 + .33 * progress, WHITE));
        }
        orb(out, stack, beam, Vec3.ZERO, size * 1.42, color(0.42 * progress, DARK_VIOLET));
        orb(out, stack, beam, Vec3.ZERO, size * 0.84, color(0.79 + 0.16 * progress, LILAC));
        orb(out, stack, beam, Vec3.ZERO, size * 0.56 * pulse, color(1, WHITE));
        for (int band = 0; band < 3; band++) {
            double theta = time * (band == 1 ? -0.39 : 0.51) + band * 2.1;
            Vec3 normal = beam.forward().scale(0.64).add(beam.point(0, 0.77, theta)).normalize();
            Basis ring = Basis.from(normal);
            arcRing(out, stack, ring, Vec3.ZERO, size * (1.90 + band * 0.45),
                    theta * 2, 0.010 + 0.012 * progress, 0.78, detailed ? 21 : 14,
                    color(0.52 + 0.33 * progress, band == 1 ? PLASMA : LILAC));
        }
        int motes = detailed ? 20 : 8;
        for (int i = 0; i < motes; i++) {
            double cycle = time / (4.8 + i % 5 * 0.61) + i * 0.618033989;
            double fraction = cycle - Math.floor(cycle);
            double wing = 1 - fraction * fraction;
            double theta = i * GOLDEN_ANGLE + time * 0.38 + fraction * 3;
            Vec3 a = beam.point((i % 4 - 1.4) * 0.94 * wing, (0.7 + 0.82 * progress) * wing, theta);
            Vec3 b = a.scale(0.77);
            line(out, stack, a, b, 0.013 + 0.009 * progress,
                    color(Math.min(1, fraction * 8) * (0.43 + 0.48 * progress), i % 3 == 0 ? WHITE : PLASMA));
        }
    }

    static void fire(MultiBufferSource.BufferSource buffers, PoseStack stack, Basis beam, double length,
                     double time, Vec3 end, Direction wall, Vec3 entity, boolean detailed) {
        double opening = Math.clamp(time / 1.45, 0, 1);
        double closing = Math.clamp((FIRE_TICKS - time) / 5, 0, 1);
        double envelope = (0.38 + 0.62 * (1 - (1 - opening) * (1 - opening))) * Math.pow(closing, 0.78);
        double radius = RADIUS * envelope * (0.951 + 0.049 * Mth.sin((float) (time * 2.1)));
        int sides = detailed ? 14 : 8;
        var out = buffers.getBuffer(SILVER);
        if (length > 0.005) {
            tube(out, stack, beam, length, RADIUS, 12, color(.18 * closing, PLASMA));
            visualBeam(stack, beam, length, radius, time, sides, closing, 0x9988b5, 0xddd5e6);
            tube(out, stack, beam, length, radius * .32, sides, color(.84 * closing, 0xe6d6e9));
        }
        orb(out, stack, beam, Vec3.ZERO, radius * 0.58, color(.74 * closing, 0xdad2e6));
        if (entity != null && (wall == null || end.distanceToSqr(entity) > 0.18)) {
            impact(out, stack, entity, Basis.from(beam.forward().reverse()), radius, time, closing, detailed);
        }
        if (wall != null) {
            Vec3 normal = Vec3.atLowerCornerOf(wall.getNormal());
            // A tiny normal bias makes the ring visible on the exact hit face without z-fighting.
            impact(out, stack, end.add(normal.scale(0.025)), Basis.from(normal), radius, time, closing, detailed);
        }
        buffers.endBatch(SILVER);
    }

    static void visualBeam(PoseStack stack, Basis basis, double length, double radius, double time, int sides,
                           double opacity, int halo, int core) {
        visualBeam(stack, basis, length, radius, time, sides, opacity, halo, core, PLASMA_TYPE);
    }

    static void visualBeam(PoseStack stack, Basis basis, double length, double radius, double time, int sides,
                           double opacity, int halo, int core, RenderType material) {
        var out = CinematicMaterials.SHEETS.getBuffer(material);
        double emission = (.55 + .45 * CinematicMaterials.emission()) * opacity;
        plasma(out, stack, basis, length, radius, time, sides, color(.28 * emission, halo));
        plasma(out, stack, basis, length, radius * .42, time, sides, color(.94 * emission, core));
        CinematicMaterials.SHEETS.endBatch(material);
    }

    private static void plasma(VertexConsumer out, PoseStack stack, Basis beam, double length, double radius,
                               double time, int sides, int dye) {
        float scroll = (float) (-time * 0.39);
        float endV = scroll + (float) (length / 2.8);
        Vec3 end = beam.forward().scale(length);
        Vec3 left = beam.point(0, radius, 0);
        for (int i = 1; i <= sides; i++) {
            double angle = i * Math.TAU / sides;
            Vec3 right = beam.point(0, radius, angle);
            Vec3 normal = left.add(right).normalize();
            float u0 = (i - 1F) / sides, u1 = i / (float) sides;
            textured(out, stack, left, normal, u0, scroll, dye);
            textured(out, stack, left.add(end), normal, u0, endV, dye);
            textured(out, stack, right.add(end), normal, u1, endV, dye);
            textured(out, stack, right, normal, u1, scroll, dye);
            left = right;
        }
    }

    private static void tube(VertexConsumer out, PoseStack stack, Basis beam, double length,
                             double radius, int sides, int dye) {
        Vec3 end = beam.forward().scale(length);
        Vec3 a = beam.point(0, radius, 0);
        for (int i = 1; i <= sides; i++) {
            Vec3 b = beam.point(0, radius, i * Math.TAU / sides);
            tri(out, stack, a, b, b.add(end), dye);
            tri(out, stack, a, b.add(end), a.add(end), dye);
            a = b;
        }
    }

    private static void textured(VertexConsumer out, PoseStack stack, Vec3 p, Vec3 normal, float u, float v, int dye) {
        var pose = stack.last();
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(dye)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void impact(VertexConsumer out, PoseStack stack, Vec3 at, Basis face,
                               double radius, double time, double fade, boolean detailed) {
        double pulse = 1 - (time % 6) / 6;
        orb(out, stack, face, at.add(face.forward().scale(radius * 0.13)), radius * 0.70,
                color(fade, WHITE));
        orb(out, stack, face, at, radius * 0.96, color(fade * 0.45, PLASMA));
        for (int ring = 0; ring < 2; ring++) {
            double spread = radius * (1.26 + ring * 0.52 + (1 - pulse) * 1.2);
            arcRing(out, stack, face, at.add(face.forward().scale(0.045 + ring * 0.075)),
                    spread, time * 0.27 + ring * 2.3, radius * (0.055 - ring * 0.018), ring == 0 ? 1 : 0.70,
                    detailed ? 24 : 15, color(fade * (0.50 + 0.41 * pulse), ring == 0 ? LILAC : PLASMA));
        }
        int fragments = detailed ? 7 : 4;
        for (int i = 0; i < fragments; i++) {
            double cycle = time / (5.0 + i % 4) + i * 0.618033989;
            double life = cycle - Math.floor(cycle);
            double angle = i * GOLDEN_ANGLE + Math.floor(cycle) * 1.67;
            Vec3 mid = at.add(face.point(0.14 + life * 0.62, (0.25 + life * 1.30) * radius * 1.6, angle));
            Vec3 tip = mid.add(face.point(0.08 + life * 0.27, radius * 0.47, angle + 0.25));
            double alpha = fade * (1 - life);
            if (i % 4 == 0) {
                shortBolt(out, stack, at, tip, i * 127L + (long) (time * 2), radius * 0.046, 0.07,
                        color(0.77 * alpha, LILAC));
            } else {
                Vec3 wing = face.point(0, radius * (i % 4 == 1 ? 0.33 : 0.075), angle + Math.PI / 2);
                tri(out, stack, mid.subtract(wing), mid.add(wing), tip,
                        color(i % 4 == 1 ? 0.43 * alpha : 0.95 * alpha, i % 4 == 1 ? VOID : PLASMA));
            }
        }
    }

    private static void arcRing(VertexConsumer out, PoseStack stack, Basis face, Vec3 center, double radius,
                                double phase, double width, double span, int steps, int dye) {
        for (int i = 0; i < steps; i++) {
            double a = phase + Math.TAU * span * i / steps;
            double b = phase + Math.TAU * span * (i + 1) / steps;
            Vec3 p = center.add(face.point(0, radius - width, a));
            Vec3 q = center.add(face.point(0, radius + width, a));
            Vec3 r = center.add(face.point(0, radius + width, b));
            Vec3 s = center.add(face.point(0, radius - width, b));
            tri(out, stack, p, q, r, dye);
            tri(out, stack, p, r, s, dye);
        }
    }

    private static void orb(VertexConsumer out, PoseStack stack, Basis frame, Vec3 center, double radius, int dye) {
        if (radius <= 0.001) return;
        int rings = 6, sides = 10;
        for (int ring = 0; ring < rings; ring++) {
            double a = Math.PI * ring / rings, b = Math.PI * (ring + 1) / rings;
            for (int i = 0; i < sides; i++) {
                double angle = Math.TAU * i / sides, next = Math.TAU * (i + 1) / sides;
                Vec3 p = center.add(frame.point(radius * Math.cos(a), radius * Math.sin(a), angle));
                Vec3 q = center.add(frame.point(radius * Math.cos(a), radius * Math.sin(a), next));
                Vec3 r = center.add(frame.point(radius * Math.cos(b), radius * Math.sin(b), next));
                Vec3 s = center.add(frame.point(radius * Math.cos(b), radius * Math.sin(b), angle));
                tri(out, stack, p, q, r, dye);
                tri(out, stack, p, r, s, dye);
            }
        }
    }
}
