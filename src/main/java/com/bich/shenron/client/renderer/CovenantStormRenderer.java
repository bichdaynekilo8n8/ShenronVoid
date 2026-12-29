package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ShenronSwordRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** Depth-tested meshes used only by Shattered Covenant. */
final class CovenantStormRenderer {
    private static final int VOID = 0x11071F, VIOLET = 0x8E4BFF, CYAN = 0x46E4FE, WHITE = 0xE1FAFF;
    private static final double TAU = Math.PI * 2;
    private static final double COLUMN_BASE = 1.44, COLUMN_TOP = 2.08;
    private static final int COLUMN_SIDES = 18;
    // Leave room for the Phase 1 shoulders inside the narrowest part of the faceted veil.
    private static final double COLUMN_WIDTH_SCALE = Math.max(CAGE_SCALE,
            (ARRIVAL_DISTANCE + .84) / (COLUMN_BASE * Math.cos(Math.PI / COLUMN_SIDES)));
    static final double DEATH_RIFT_HEIGHT = 20.1;

    private CovenantStormRenderer() { }

    static double darkness(double age) {
        return envelope(age, 70, 229, SILENCE, END) * .89;
    }

    static void dome(VertexConsumer out, PoseStack pose, double age) {
        double dark = darkness(age);
        if (dark <= 0) return;
        for (int band = 0; band < 4; band++) for (int i = 0; i < 20; i++) {
            Vec3 a = skyPoint(i, band), b = skyPoint(i + 1, band);
            Vec3 c = skyPoint(i, band + 1), d = skyPoint(i + 1, band + 1);
            int tint = color(dark * (1 - band * .12), band < 2 ? 0x08050F : 0x180A2D);
            tri(out, pose, a, b, c, tint);
            tri(out, pose, b, d, c, tint);
        }
    }

    private static Vec3 skyPoint(int segment, int band) {
        double yaw = segment * TAU / 20, elevation = band * Math.PI / 8;
        return polar(92 * Math.sin(elevation), yaw, 92 * Math.cos(elevation));
    }

    static void clouds(VertexConsumer out, PoseStack pose, double age, boolean detail) {
        clouds(out, pose, age, detail, envelope(age, 79, 225, 426, END), 1, false);
    }

    static void clouds(VertexConsumer out, PoseStack pose, double age, boolean detail, double alpha,
                       double spread, boolean returning) {
        if (alpha <= 0) return;
        int segments = detail ? 36 : 20;
        for (int lane = 0; lane < (detail ? 5 : 3); lane++) {
            double spin = age * (returning ? .013 + lane * .0018 : -.013 - lane * .0018) + lane * 1.96;
            for (int i = 0; i < segments; i++) {
                double u = (double) i / segments, v = (double) (i + 1) / segments;
                Vec3 a = cloud(u, spin, lane, 0, spread), b = cloud(v, spin, lane, 0, spread);
                Vec3 c = cloud(u, spin, lane, 1, spread), d = cloud(v, spin, lane, 1, spread);
                double wisps = .67 + .33 * Math.cos(u * 27 + lane * 4 + age * .055);
                int mist = color(alpha * Math.sin(Math.PI * u) * (.28 + .32 * wisps), lane % 2 == 0 ? 0x281447 : 0x140B28);
                tri(out, pose, a, b, c, mist);
                tri(out, pose, b, d, c, mist);
                if (detail && wisps > .74) line(out, pose, a.lerp(c, .25), b.lerp(d, .25), .22,
                        color(alpha * wisps * .19, VIOLET));
            }
        }
    }

    private static Vec3 cloud(double u, double spin, int lane, int edge, double spread) {
        double angle = spin + 4.5 * u;
        double radius = 4.5 + 39 * u + lane * 2.4;
        double width = (2.3 + 5.4 * Math.sin(u * Math.PI)) * (.8 + .2 * Math.sin(angle * 3 + lane));
        return polar((radius + width * edge) * spread, angle, 24 + lane * 2.9 + Math.sin(angle * 2.3) * 1.8 + edge * 1.2);
    }

    static void rift(VertexConsumer out, PoseStack pose, double age, int segments) {
        double open = envelope(age, RIFT, 243, 368, 449);
        portal(out, pose, age, segments, open, .86 - .28 * materialization(age));
    }

    private static void portal(VertexConsumer out, PoseStack pose, double age, int segments, double open, double opacity) {
        if (open <= 0) return;
        double rotation = .31 + age * .004;
        double aperture = PORTAL_RADIUS * open;
        int fill = color(open * opacity, VOID);
        Vec3 previous = portalEdge(0, rotation, aperture);
        for (int i = 1; i <= segments; i++) {
            Vec3 next = portalEdge(i * TAU / segments, rotation, aperture);
            // This winding faces the floor. SILVER is two-sided and only writes color.
            tri(out, pose, PORTAL_CENTER, previous, next, fill);
            line(out, pose, previous, next, .115 * open, color(open * .83, i % 3 == 0 ? CYAN : VIOLET));
            if (i % 3 == 0)
                line(out, pose, previous.lerp(PORTAL_CENTER, .08), next.lerp(PORTAL_CENTER, .08),
                        .036, color(open * .66, WHITE));
            previous = next;
        }
        int strands = segments >= 32 ? 3 : 2;
        int pieces = segments >= 32 ? 12 : 8;
        for (int i = 0; i < strands; i++) {
            double spin = -age * .044 + i * TAU / strands;
            previous = PORTAL_CENTER.add(polar(aperture * .20, spin, 0));
            for (int j = 1; j <= pieces; j++) {
                double f = (double) j / pieces;
                Vec3 next = PORTAL_CENTER.add(polar(aperture * (.20 + .73 * f), spin + f * 2.5, 0));
                line(out, pose, previous, next, .065, color(open * .65 * Math.sin(Math.PI * f),
                        i == 0 ? CYAN : VIOLET));
                previous = next;
            }
        }
        int sparks = segments >= 32 ? 5 : 3;
        for (int i = 0; i < sparks; i++) {
            double angle = .46 + i * TAU / sparks;
            Vec3 edge = portalEdge(angle, rotation, aperture).subtract(PORTAL_CENTER);
            Vec3 end = edge.add(polar(4.2 * open, angle + rotation + .34, 0));
            planarBolt(out, pose, PORTAL_HEIGHT, edge, end, 7814 + i * 89L + (long) age / 4,
                    .085, .82, color(open * .77, i % 2 == 0 ? CYAN : VIOLET));
        }
    }

    private static Vec3 portalEdge(double angle, double rotation, double aperture) {
        double jagged = 1 + .11 * Math.sin(angle * 7) + .06 * Math.cos(angle * 13);
        return PORTAL_CENTER.add(polar(aperture * jagged, angle + rotation, 0));
    }

    static void planarBolt(VertexConsumer out, PoseStack pose, double y, Vec3 start, Vec3 end,
                           long seed, double width, double jitter, int color) {
        pose.pushPose();
        try {
            pose.translate(0, y, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            boundedBolt(out, pose, new Vec3(start.x, start.z, 0), new Vec3(end.x, end.z, 0),
                    seed, 5, width, jitter, color);
        } finally {
            pose.popPose();
        }
    }

    static void rift(VertexConsumer out, PoseStack pose, double age, int segments, double open) {
        if (open <= 0) return;
        pose.pushPose();
        try {
            pose.translate(0, DEATH_RIFT_HEIGHT - PORTAL_HEIGHT, 0);
            portal(out, pose, -age, segments, open, .72);
        } finally {
            pose.popPose();
        }
    }

    private static double columnHeight(double age) {
        return (6 + (COLUMN_HEIGHT - 6) * ShenronSwordRules.between(age, SWORD_IMPACT + 4, EMERGE + 4)) * CAGE_SCALE;
    }

    static Vec3 columnEdge(double age, double angle, double y) {
        double height = columnHeight(age);
        double side = Math.round(angle * COLUMN_SIDES / TAU) * TAU / COLUMN_SIDES;
        return polar(COLUMN_BASE * COLUMN_WIDTH_SCALE, side, .02)
                .lerp(polar(COLUMN_TOP * COLUMN_WIDTH_SCALE, side + .48, height),
                        Math.clamp((y - .02) / (height - .02), 0, 1));
    }

    static void column(VertexConsumer out, PoseStack pose, double age, boolean detail) {
        double energy = envelope(age, SWORD_IMPACT + 4, EMERGE + 4, LAND + 4, GRIP);
        if (energy <= 0) return;
        double height = columnHeight(age);
        double baseRadius = COLUMN_BASE * COLUMN_WIDTH_SCALE, topRadius = COLUMN_TOP * COLUMN_WIDTH_SCALE;
        double transparency = energy * (.14 - .045 * materialization(age));
        for (int i = 0; i < COLUMN_SIDES; i++) {
            double a = i * TAU / COLUMN_SIDES, b = (i + 1) * TAU / COLUMN_SIDES;
            Vec3 start = polar(baseRadius, a, .02), end = polar(baseRadius, b, .02);
            Vec3 upperStart = polar(topRadius, a + .48, height), upperEnd = polar(topRadius, b + .48, height);
            int veil = color(transparency, i % 3 == 0 ? CYAN : VIOLET);
            tri(out, pose, start, end, upperStart, veil);
            tri(out, pose, end, upperStart, upperEnd, veil);
        }
        int strands = detail ? 5 : 3;
        double stroke = .09 * Math.sqrt(CAGE_SCALE);
        for (int i = 0; i < strands; i++) {
            Vec3 last = polar(.8 * COLUMN_WIDTH_SCALE, age * -.12 + i * TAU / strands, 0);
            for (int j = 1; j <= 15; j++) {
                double t = j / 15D;
                Vec3 next = polar((.8 + 1.2 * t) * COLUMN_WIDTH_SCALE, age * -.12 + i * TAU / strands + t * 8.4, height * t);
                line(out, pose, last, next, stroke, color(energy * (.74 - .47 * t), i % 2 == 0 ? CYAN : VIOLET));
                last = next;
            }
        }
    }

    static void impact(VertexConsumer out, PoseStack pose, double age, int segments, boolean detail) {
        double elapsed = age - SWORD_IMPACT;
        double cracks = envelope(elapsed, 0, 9, 43, 89);
        if (cracks > 0) for (int i = 0; i < (detail ? 12 : 6); i++) {
            double angle = i * TAU / (detail ? 12 : 6);
            double spread = ShenronSwordRules.between(elapsed, 0, 18);
            Vec3 point = polar(.38, angle, .036);
            for (int j = 1; j <= 5; j++) {
                Vec3 next = polar((1.5 + i % 3 * .27) * j * spread, angle + Math.sin(i * 11 + j * 6) * .11, .038);
                line(out, pose, point, next, .135, color(cracks * .88, VOID));
                line(out, pose, point.add(0, .004, 0), next.add(0, .004, 0), .044, color(cracks * .78, i % 3 == 0 ? CYAN : VIOLET));
                point = next;
            }
        }
        double pulse = envelope(elapsed, 0, 1.6, 7, 18);
        if (pulse > 0) {
            ring(out, pose, .4 + elapsed * .46, .27, segments, 0, color(pulse * .92, CYAN));
            ring(out, pose, .3 + elapsed * .79, .14, segments, .08, color(pulse * .87, WHITE));
            for (int i = 0; i < 5; i++) {
                Vec3 end = polar(6 + i % 3, i * TAU / 5 + .47, 5 + i % 3 * 4);
                boundedBolt(out, pose, Vec3.ZERO, end, 781 + i * 77L + (long) elapsed / 3,
                        detail ? 8 : 5, .12, .86, color(pulse, i % 2 == 0 ? CYAN : VIOLET));
            }
        }
        double finale = ShenronSwordRules.between(age, END - 2, END - .35);
        if (finale > 0) for (int i = 0; i < 4; i++) {
            Vec3 high = polar(2.2 + i % 3, i * TAU / 4, 17 + i * 2.3);
            boundedBolt(out, pose, high, polar(.8, i * TAU / 4, .1),
                    27311 + i * 89L, 12, .2, 1.15, color(finale, i % 2 == 0 ? CYAN : WHITE));
        }
    }

    private static Vec3 polar(double radius, double angle, double y) {
        return new Vec3(radius * Math.cos(angle), y, radius * Math.sin(angle));
    }
}
