package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Original, low-poly energy skull. +Z is the exact projectile heading. */
final class LindverDragonVolleyMesh extends RenderType {
    static final RenderType CARAPACE = CinematicRenderPipeline.mesh("lindver_dragon_carapace",
            CinematicRenderPipeline.WHITE, VertexFormat.Mode.TRIANGLES, true, true);

    private static final int BLACK = 0x170d25, RIDGE = 0x3b2058, LAVENDER = 0xb780ff,
            VIOLET = 0x8b40e3, MAGENTA = 0xe76bff, WHITE = 0xfbeaff;
    private static final double[][] BASE = {
            {-.64, 1}, {.64, 1}, {1, .55}, {1, -.55},
            {.64, -1}, {-.64, -1}, {-1, -.55}, {-1, .55}
    };
    private static final Face[] SKULL = skull(), JAW = jaw();
    private record Face(Vec3 a, Vec3 b, Vec3 c, int rgb) {}

    private LindverDragonVolleyMesh() {
        super("lindver_dragon_mesh", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES,
                1024, false, false, () -> {}, () -> {});
    }

    static void head(VertexConsumer out, PoseStack stack, double age, double opacity) {
        emit(out, stack, SKULL, opacity);
        stack.pushPose();
        stack.translate(0, -.075, -.19);
        double open = (.20 + .17 * ease(age / 2.8)) + .075 * Math.sin(age * 1.25);
        stack.mulPose(Axis.XP.rotation((float) open));
        emit(out, stack, JAW, opacity);
        stack.popPose();
    }

    static void mouth(VertexConsumer out, PoseStack stack, double age, double opacity) {
        double pulse = .9 + .1 * Math.sin(age * 1.5);
        gem(out, stack, new Vec3(0, -.105, .27), .138 * pulse, .069, .202,
                color(.88 * opacity, VIOLET), color(.96 * opacity, WHITE));
        for (int side = -1; side <= 1; side += 2) {
            Vec3 inner = new Vec3(side * .267, .078, .104);
            Vec3 outer = new Vec3(side * .294, .124, -.058);
            line(out, stack, outer, inner, .014, color(opacity * .78, WHITE));
        }
    }

    static void tail(PoseStack stack, double length, double time, double opacity, boolean detail) {
        if (length < .06 || opacity < .015) return;
        var out = CinematicMaterials.SHEETS.getBuffer(CinematicMaterials.FLOW);
        int steps = detail ? 11 : 7, sides = detail ? 6 : 4;
        for (int i = 0; i < steps; i++) {
            double a = i / (double)steps, b = (i + 1.0) / steps;
            double turnA = time * .27 - a * 4.5, turnB = time * .27 - b * 4.5;
            double sizeA = Math.pow(1 - a, .84), sizeB = Math.pow(1 - b, .84);
            float u0 = (float)(2 * a - time * .034), u1 = (float)(2 * b - time * .034);
            for (int side = 0; side < sides; side++) {
                double p = side * Math.TAU / sides, q = (side + 1) * Math.TAU / sides;
                int rgb = side % 2 == 0 ? 0x9985ac : 0xb7a5c3;
                int start = color(opacity * sizeA * .68 * CinematicMaterials.emission(), rgb);
                int end = color(opacity * sizeB * .68 * CinematicMaterials.emission(), rgb);
                var normal = new Vec3(Math.cos(p + turnA), Math.sin(p + turnA), 0);
                CinematicMaterials.quad(out, stack, streamPoint(a, p + turnA, length, sizeA),
                        streamPoint(b, p + turnB, length, sizeB), streamPoint(b, q + turnB, length, sizeB),
                        streamPoint(a, q + turnA, length, sizeA), normal, u0, u1,
                        side / (float)sides, (side + 1F) / sides, start, end, LightTexture.FULL_BRIGHT);
            }
        }
        CinematicMaterials.SHEETS.endBatch(CinematicMaterials.FLOW);
    }

    private static Vec3 streamPoint(double fraction, double angle, double length, double taper) {
        double radius = .41 * taper * (.84 + .16 * Math.cos((angle + fraction * 2.4) * 3));
        return new Vec3(Math.cos(angle) * radius + Math.sin(fraction * 8) * .12 * fraction,
                Math.sin(angle) * radius, -.23 - length * fraction);
    }

    static void orb(VertexConsumer out, PoseStack stack, double scale, double opacity) {
        gem(out, stack, Vec3.ZERO, .26 * scale, .30 * scale, .26 * scale,
                color(opacity * .99, BLACK), color(opacity * .77, VIOLET));
        gem(out, stack, new Vec3(0, .02, .02), .138 * scale, .172 * scale, .17 * scale,
                color(opacity * .62, MAGENTA), color(opacity * .91, WHITE));
        ring(out, stack, .33 * scale, .018 * scale, 16, 0, color(opacity * .65, LAVENDER));
    }

    static void discharge(VertexConsumer out, PoseStack stack, double elapsed, boolean detail) {
        double t = clamp(elapsed / 8);
        double fade = 1 - t;
        if (fade <= 0) return;
        gem(out, stack, Vec3.ZERO, .24 * fade, .24 * fade, .62 * fade,
                color(.82 * fade, MAGENTA), color(.95 * fade, WHITE));
        crossRing(out, stack, .16 + 1.88 * ease(t), .064 * fade, 26, color(.78 * fade, LAVENDER));
        if (detail) crossRing(out, stack, .14 + 1.37 * ease(t), .14 * fade, 20, color(.35 * fade, VIOLET));
    }

    static void burst(VertexConsumer out, PoseStack stack, double elapsed, int seed, boolean finale,
                      boolean detail, boolean spread) {
        double t = clamp(elapsed / (finale ? 17 : 13));
        double fade = (1 - t) * (1 - t);
        if (fade <= .001) return;
        double radius = (.22 + (finale ? 2.42 : 1.82) * ease(t));
        gem(out, stack, new Vec3(0, 0, .04), (.29 + .32 * t) * fade, (.29 + .32 * t) * fade,
                .34 * fade, color(.82 * fade, MAGENTA), color(.98 * fade, WHITE));
        if (!spread) return;
        int sides = detail ? 28 : 16;
        for (int band = 0; band < (finale ? 3 : 2); band++) {
            double height = band * radius * .31;
            double r = Math.sqrt(radius * radius - height * height);
            stack.pushPose();
            stack.translate(0, 0, height);
            crossRing(out, stack, r, (.122 - .021 * band) * fade, sides, color(fade * .64, BLACK));
            crossRing(out, stack, r, (.039 - .008 * band) * fade, sides, color(fade * .88, band == 0 ? WHITE : LAVENDER));
            stack.popPose();
        }
        if (!detail) return;
        int count = finale ? 12 : 7;
        for (int i = 0; i < count; i++) {
            double angle = i * Math.TAU / count + seed * .63;
            double offset = .6 + .4 * Math.sin(i * 17.23 + seed * .85);
            Vec3 tip = new Vec3(radius * offset * Math.cos(angle), radius * offset * Math.sin(angle),
                    radius * (.18 + .42 * offset));
            if (i % 2 == 0 && t < .74) {
                boundedBolt(out, stack, Vec3.ZERO, tip.scale(.88), seed + i * 91L, 5,
                        .028 * fade, .22, color(fade * .8, MAGENTA));
            }
            gem(out, stack, tip, .08 + .085 * fade, .064 + .062 * fade, .26 * fade,
                    color(.66 * fade, RIDGE), color(.8 * fade, LAVENDER));
        }
    }

    private static void crossRing(VertexConsumer out, PoseStack stack, double radius, double width, int sides, int rgb) {
        stack.pushPose();
        stack.mulPose(Axis.XP.rotationDegrees(90));
        ring(out, stack, radius, width, sides, 0, rgb);
        stack.popPose();
    }

    private static void gem(VertexConsumer out, PoseStack stack, Vec3 center, double x, double y, double z,
                            int shadow, int light) {
        Vec3 top = center.add(0, y, 0), bottom = center.add(0, -y, 0);
        Vec3 west = center.add(-x, 0, 0), east = center.add(x, 0, 0);
        Vec3 back = center.add(0, 0, -z), front = center.add(0, 0, z);
        tri(out, stack, top, west, back, shadow);
        tri(out, stack, top, back, east, light);
        tri(out, stack, top, east, front, shadow);
        tri(out, stack, top, front, west, light);
        tri(out, stack, bottom, back, west, light);
        tri(out, stack, bottom, east, back, shadow);
        tri(out, stack, bottom, front, east, light);
        tri(out, stack, bottom, west, front, shadow);
    }

    private static Face[] skull() {
        var faces = new ArrayList<Face>();
        loft(faces, new double[][]{
                {-.36, .20, -.14, .19}, {-.17, .305, -.16, .265},
                {.062, .29, -.058, .192}, {.218, .197, -.032, .132}, {.463, .161, -.043, .092}
        }, new int[]{RIDGE, 0x512973, 0x2b1641, BLACK, 0x2d173b, BLACK, 0x2b1641, 0x512973});
        for (int side : new int[]{-1, 1}) {
            Vec3 root = new Vec3(side * .223, .18, -.15);
            spike(faces, root, new Vec3(side * .425, .34, -.49), .087, RIDGE, 0x77439d);
            spike(faces, new Vec3(side * .12, .236, -.18), new Vec3(side * .25, .409, -.51),
                    .067, RIDGE, 0x9e5bd2);
            spike(faces, new Vec3(side * .232, -.033, -.061), new Vec3(side * .351, -.141, -.304),
                    .091, BLACK, 0x743698);
            Vec3 rear = new Vec3(side * .244, .132, -.075);
            Vec3 front = new Vec3(side * .220, .075, .129);
            spike(faces, rear, front, .069, 0x4e265f, 0x2b153e);
            face(faces, new Vec3(side * .272, .076, .104), new Vec3(side * .304, .131, -.059),
                    new Vec3(side * .290, .065, -.035), MAGENTA);
            for (double z : new double[]{.205, .318, .415}) {
                spike(faces, new Vec3(side * .128, -.029, z), new Vec3(side * .119, -.106, z + .042),
                        .027, 0xb88fe8, WHITE);
            }
        }
        return faces.toArray(Face[]::new);
    }

    private static Face[] jaw() {
        var faces = new ArrayList<Face>();
        loft(faces, new double[][]{{0,.144,-.077,.056},{.20,.179,-.086,.036},
                        {.45,.152,-.071,.025},{.638,.121,-.038,.021}},
                new int[]{0x592572,RIDGE,0x291640,BLACK,BLACK,BLACK,0x291640,RIDGE});
        for (int side : new int[]{-1, 1}) {
            spike(faces, new Vec3(side * .106, .02, .515), new Vec3(side * .105, .113, .544),
                    .026, 0xb88fe8, WHITE);
            spike(faces, new Vec3(side * .116, .031, .368), new Vec3(side * .111, .111, .403),
                    .028, 0x9870c6, LAVENDER);
        }
        return faces.toArray(Face[]::new);
    }

    private static void loft(List<Face> faces, double[][] profiles, int[] pigments) {
        Vec3[][] vertices = new Vec3[profiles.length][8];
        for (int row = 0; row < profiles.length; row++) {
            double[] profile = profiles[row];
            for (int side = 0; side < 8; side++) {
                double[] point = BASE[side];
                double middle = (profile[3] + profile[2]) * .5;
                vertices[row][side] = new Vec3(point[0] * profile[1], middle + point[1] * (profile[3] - middle), profile[0]);
            }
        }
        for (int row = 1; row < profiles.length; row++) {
            for (int side = 0; side < 8; side++) {
                int next = (side + 1) % 8;
                face(faces, vertices[row - 1][side], vertices[row][side], vertices[row][next], pigments[side]);
                face(faces, vertices[row - 1][side], vertices[row][next], vertices[row - 1][next], pigments[side]);
            }
        }
        for (int row : new int[]{0, profiles.length - 1})
            for (int side = 1; side < 7; side++)
                face(faces, vertices[row][0], vertices[row][side], vertices[row][side + 1], row == 0 ? BLACK : RIDGE);
    }

    private static void spike(List<Face> faces, Vec3 base, Vec3 apex, double radius, int rgb, int edge) {
        Vec3 axis = apex.subtract(base).normalize();
        Vec3 side = axis.cross(Math.abs(axis.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(radius);
        Vec3 other = axis.cross(side);
        Vec3 a = base.add(side), b = base.add(other), c = base.subtract(side), d = base.subtract(other);
        face(faces, a,b,apex,rgb);
        face(faces, b,c,apex,edge);
        face(faces, c,d,apex,rgb);
        face(faces, d,a,apex,edge);
        face(faces, a,c,b,rgb);
        face(faces, a,d,c,rgb);
    }

    private static void face(List<Face> faces, Vec3 a, Vec3 b, Vec3 c, int rgb) {
        faces.add(new Face(a, b, c, rgb));
    }

    private static void emit(VertexConsumer out, PoseStack stack, Face[] faces, double opacity) {
        for (Face face : faces) tri(out, stack, face.a, face.b, face.c, color(opacity, face.rgb));
    }

    private static double clamp(double t) { return Math.clamp(t, 0, 1); }
    private static double ease(double t) { return 1 - Math.pow(1 - clamp(t), 3); }
}
