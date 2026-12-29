package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.line;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.shortBolt;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.tri;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_BLAST;

/** Meshes are rendered against world depth and use no particle entities or textures. */
final class VoidOrbMesh {
    private static final int INK = 0x10051a, AMETHYST = 0x57218d, PLASMA = 0xaa47ff, LILAC = 0xe9c6ff;
    private static final Face[] HIGH_SPHERE = sphere(24, 12), LOW_SPHERE = sphere(14, 7);
    private static final Face[] HOMING_SPHERE = homingSphere();
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final Vec3 UP = new Vec3(0, 1, 0);
    static final ResourceLocation ORB_HALO_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/particle/void_pulse_core.png");
    static final RenderType ORB_CORE = CinematicRenderPipeline.mesh("lindver_homing_core",
            CinematicRenderPipeline.WHITE, VertexFormat.Mode.TRIANGLES, false, true);
    static final RenderType ORB_HALO = CinematicRenderPipeline.mesh("lindver_homing_halo",
            ORB_HALO_TEXTURE, VertexFormat.Mode.QUADS, true, false);

    private record Face(Vec3 a, Vec3 b, Vec3 c, int dye) {}

    private VoidOrbMesh() {}

    static void orient(PoseStack pose, Vec3 heading) {
        if (heading.lengthSqr() < .01) return;
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(heading.x, heading.z)));
        pose.mulPose(Axis.XP.rotation((float) -Math.atan2(heading.y, heading.horizontalDistance())));
    }

    static void trailCore(VertexConsumer out, PoseStack pose, Vec3 previous, Vec3 next,
                          double startWidth, double endWidth, int near, int far) {
        Vec3 tangent = next.subtract(previous);
        Vec3 side = tangent.cross(previous.add(next)).normalize();
        if (side.lengthSqr() < .01) side = tangent.cross(UP).normalize();
        Vec3 from = side.scale(startWidth), to = side.scale(endWidth);
        Vec3 a = previous.add(from), b = previous.subtract(from), c = next.add(to), d = next.subtract(to);
        var transform = pose.last();
        CinematicMaterials.vertex(out, transform, a, UP, .5F, .5F, near, LightTexture.FULL_BRIGHT);
        CinematicMaterials.vertex(out, transform, b, UP, .5F, .5F, near, LightTexture.FULL_BRIGHT);
        CinematicMaterials.vertex(out, transform, c, UP, .5F, .5F, far, LightTexture.FULL_BRIGHT);
        CinematicMaterials.vertex(out, transform, b, UP, .5F, .5F, near, LightTexture.FULL_BRIGHT);
        CinematicMaterials.vertex(out, transform, d, UP, .5F, .5F, far, LightTexture.FULL_BRIGHT);
        CinematicMaterials.vertex(out, transform, c, UP, .5F, .5F, far, LightTexture.FULL_BRIGHT);
    }

    static void homingCore(VertexConsumer out, PoseStack pose, double radius) {
        drawSphere(out, pose, radius, 1, HOMING_SPHERE, true, 0);
    }

    static void homingShell(VertexConsumer out, PoseStack pose, double radius, double time, double alpha, boolean detailed) {
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(24));
        band(out, pose, radius, time * .48, detailed ? 16 : 10, alpha, .21, PLASMA);
        pose.mulPose(Axis.ZP.rotationDegrees(78));
        band(out, pose, radius * .94, time * -.54, detailed ? 14 : 8, alpha * .80, .16, AMETHYST);
        pose.popPose();
    }

    private static Face[] homingSphere() {
        var faces = sphere(10, 5);
        for (int i = 0; i < faces.length; i++) {
            var face = faces[i];
            double facet = (.5 + .5 * Math.sin(i * 1.73)) * .26;
            double brightness = Math.clamp(.57 + facet + face.a.y * .22, 0, 1);
            faces[i] = new Face(face.a, face.b, face.c, mix(0x6643b0, 0xffefff, brightness));
        }
        return faces;
    }

    static void core(VertexConsumer out, PoseStack pose, double radius, double time, boolean detailed) {
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotation((float) (.06 * time)));
        pose.mulPose(Axis.YP.rotation((float) (-.075 * time)));
        drawSphere(out, pose, .66 * radius, 1, detailed ? HIGH_SPHERE : LOW_SPHERE, true, INK);
        pose.popPose();
    }

    static void orb(VertexConsumer out, PoseStack pose, double radius, double tail, double time,
                    long seed, double alpha, boolean charge, boolean detailed) {
        int segments = detailed ? 32 : 18;
        if (tail > .04) drawTail(out, pose, radius, tail, time, alpha, detailed);
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotation((float) (.085 * time)));
        pose.mulPose(Axis.XP.rotationDegrees(29));
        band(out, pose, radius, time * .16, segments, alpha, .11, PLASMA);
        pose.popPose();
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotation((float) (-.11 * time)));
        pose.mulPose(Axis.YP.rotationDegrees(34));
        pose.mulPose(Axis.XP.rotationDegrees(112));
        band(out, pose, radius * .88, -time * .22, segments, alpha * .84, .16, AMETHYST);
        runes(out, pose, radius * .98, -time * .11, alpha, detailed ? 10 : 5);
        pose.popPose();

        int shards = detailed ? 10 : 5;
        for (int i = 0; i < shards; i++) {
            double angle = i * GOLDEN_ANGLE + time * (i % 2 == 0 ? .125 : -.15);
            double lat = .78 * Math.sin(i * .95 + time * .05);
            Vec3 at = polar(lat, angle).scale(radius * (.92 + .025 * Math.sin(i + time * .3)));
            crystal(out, pose, at, radius * (.031 + .009 * (i % 3)), color(alpha * .8, i % 3 == 0 ? LILAC : PLASMA));
        }

        int arcs = detailed ? 5 : 2;
        for (int i = 0; i < arcs; i++) {
            double phase = time * .13 + i * GOLDEN_ANGLE;
            Vec3 from = polar(Math.sin(phase) * .83, phase).scale(radius * (charge ? 1.36 : .99));
            Vec3 to = polar(Math.sin(phase + 1) * .57, phase + .53).scale(radius * .68);
            shortBolt(out, pose, from, to, seed + i * 137 + (long) (time / 3) * 97,
                    .019 * radius, .13 * radius, color(alpha * (charge ? .66 : .53), LILAC));
        }
    }

    private static void band(VertexConsumer out, PoseStack pose, double radius, double phase, int segments,
                             double alpha, double width, int tint) {
        for (int i = 0; i < segments; i++) {
            double a = i * Math.TAU / segments, b = (i + 1) * Math.TAU / segments;
            double ea = Math.sin(3 * a + phase) * .16, eb = Math.sin(3 * b + phase) * .16;
            double crest = .5 + .5 * Math.sin(a * 3 - phase * 2);
            double w = width * (.54 + .46 * crest);
            Vec3 p = polar(ea - w, a).scale(radius), q = polar(ea + w, a).scale(radius);
            Vec3 r = polar(eb - w, b).scale(radius), s = polar(eb + w, b).scale(radius);
            int dye = color(alpha * (.22 + .59 * crest), mix(tint, LILAC, crest * crest * .65));
            tri(out, pose, p, q, s, dye);
            tri(out, pose, p, s, r, dye);
            if (crest > .7) line(out, pose, q, s, radius * .008, color(alpha * crest, LILAC));
        }
    }

    private static void runes(VertexConsumer out, PoseStack pose, double radius, double angle, double alpha, int count) {
        for (int i = 0; i < count; i++) {
            double around = angle + i * Math.TAU / count;
            Vec3 top = polar(.40, around).scale(radius);
            Vec3 left = polar(.28, around - .081).scale(radius);
            Vec3 right = polar(.28, around + .081).scale(radius);
            Vec3 foot = polar(.18, around + (i % 2 == 0 ? -.042 : .042)).scale(radius);
            int ink = color(alpha * .68, LILAC);
            line(out, pose, left, top, radius * .011, ink);
            line(out, pose, top, right, radius * .011, ink);
            line(out, pose, i % 3 == 0 ? right : left, foot, radius * .009, ink);
        }
    }

    private static void drawTail(VertexConsumer out, PoseStack pose, double radius, double length, double time,
                                 double alpha, boolean detailed) {
        int parts = detailed ? 16 : 8;
        for (int arm = 0; arm < (detailed ? 3 : 2); arm++) {
            double turn = arm * Math.TAU / 3 - time * .32;
            Vec3 last = tailPoint(0, length, radius, turn);
            for (int i = 1; i <= parts; i++) {
                double t = i / (double) parts;
                Vec3 next = tailPoint(t, length, radius, turn);
                double fade = (1 - t) * (1 - t);
                line(out, pose, last, next, radius * .14 * fade, color(alpha * fade * .28, AMETHYST));
                line(out, pose, last, next, radius * .045 * fade, color(alpha * fade * .76, PLASMA));
                last = next;
            }
        }
        int echoes = detailed ? 6 : 3;
        for (int i = echoes; i >= 1; i--) {
            double t = i / (double) (echoes + 1);
            double fade = 1 - t;
            Vec3 at = new Vec3(0, 0, -.62 * length * t);
            crystal(out, pose, at, radius * (.26 + .26 * fade), color(alpha * fade * .17, AMETHYST));
            Vec3 wisp = tailPoint(t, length, radius, time * .16 + i * GOLDEN_ANGLE);
            smoke(out, pose, wisp, radius * (.25 + t * .34), alpha * fade * .38);
        }
    }

    private static void smoke(VertexConsumer out, PoseStack pose, Vec3 center, double size, double alpha) {
        var transform = pose.last();
        int tint = color(alpha, 0x29143e);
        for (int plane = 0; plane < 2; plane++) {
            for (int i = 0; i < 6; i++) {
                double a = i * Math.TAU / 6, b = (i + 1) * Math.TAU / 6;
                double u = Math.cos(a) * size, v = Math.cos(b) * size;
                ShenronVfxGeometry.surface(out.addVertex(transform, (float) center.x, (float) center.y, (float) center.z).setColor(tint));
                ShenronVfxGeometry.surface(out.addVertex(transform, (float) (center.x + u * (1 - plane)), (float) (center.y + u * plane),
                        (float) (center.z + Math.sin(a) * size * 1.4)).setColor(0x0029143e));
                ShenronVfxGeometry.surface(out.addVertex(transform, (float) (center.x + v * (1 - plane)), (float) (center.y + v * plane),
                        (float) (center.z + Math.sin(b) * size * 1.4)).setColor(0x0029143e));
            }
        }
    }

    private static Vec3 tailPoint(double t, double length, double radius, double phase) {
        double turn = phase + t * 8;
        double width = radius * (.66 - .39 * t);
        return new Vec3(Math.cos(turn) * width, Math.sin(turn) * width, -length * t);
    }

    static void impact(VertexConsumer out, PoseStack pose, double t, double time, double viewDistance,
                       long seed, boolean detailed) {
        if (t >= 1) return;
        double expansion = 1 - Math.pow(1 - Math.min(1, t * 1.8), 3);
        double fade = (1 - t) * (1 - t);
        double sphereRadius = .26 + expansion * (VOID_ORB_BLAST * .82 - .26);
        // The luminous sphere represents the burst material. The square wave and cube show the damage bounds.
        double volumeAlpha = fade * Math.clamp((viewDistance / sphereRadius - .35) / 1.15, .12, 1);
        drawSphere(out, pose, sphereRadius * .56, volumeAlpha * .39, LOW_SPHERE, false, AMETHYST);
        drawSphere(out, pose, sphereRadius * .78, volumeAlpha * .19, LOW_SPHERE, false, PLASMA);
        if (t < .27) drawSphere(out, pose, sphereRadius * .32, volumeAlpha * (1 - t / .27) * .79,
                LOW_SPHERE, false, LILAC);
        for (int axis = 0; axis < 3; axis++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(axis * 58));
            pose.mulPose(Axis.XP.rotationDegrees(20 + axis * 56));
            band(out, pose, sphereRadius, time * -.17 + axis * 2, detailed ? 30 : 16,
                    fade * .93, .086, axis == 1 ? LILAC : PLASMA);
            pose.popPose();
        }

        double reach = VOID_ORB_BLAST * (.12 + .88 * expansion);
        boxEdges(out, pose, VOID_ORB_BLAST, fade);
        squareWave(out, pose, reach, Math.min(.31, reach * .24), color(fade * .93, LILAC));
        squareWave(out, pose, reach * .86, Math.min(.14, reach * .12), color(fade * .7, PLASMA));

        int fragments = detailed ? 30 : 13;
        double phase = ((seed ^ (seed >>> 32)) & 0xffffL) * .0001;
        for (int i = 0; i < fragments; i++) {
            double angle = phase + i * GOLDEN_ANGLE;
            double lat = Math.asin(2 * (i + .5) / fragments - 1);
            Vec3 direction = polar(lat, angle);
            double distance = .3 + (1 - (1 - t) * (1 - t)) * (VOID_ORB_BLAST - 1.1 - i % 6 * .30);
            Vec3 at = direction.scale(distance);
            if (i < (detailed ? 6 : 3) && t < .32) {
                shortBolt(out, pose, direction.scale(sphereRadius * .24), direction.scale(sphereRadius * .93),
                        seed + i * 157 + (long) (time / 2) * 41, .036, .19, color((1 - t / .32) * .85, LILAC));
            }
            int shade = color(fade * .85, i % 4 == 0 ? LILAC : PLASMA);
            crystal(out, pose, at, (.08 + .024 * (i % 4)) * (1 - t), shade);
            line(out, pose, at, at.subtract(direction.scale((.36 + i % 3 * .23) * (1 - t))),
                    .028 * (1 - t), shade);
        }
    }

    private static void squareWave(VertexConsumer out, PoseStack pose, double edge, double width, int tint) {
        double inner = edge - width;
        Vec3 a = new Vec3(-edge, 0, -edge), b = new Vec3(edge, 0, -edge);
        Vec3 c = new Vec3(edge, 0, edge), d = new Vec3(-edge, 0, edge);
        Vec3 p = new Vec3(-inner, 0, -inner), q = new Vec3(inner, 0, -inner);
        Vec3 r = new Vec3(inner, 0, inner), s = new Vec3(-inner, 0, inner);
        tri(out, pose, a, b, q, tint); tri(out, pose, a, q, p, tint);
        tri(out, pose, b, c, r, tint); tri(out, pose, b, r, q, tint);
        tri(out, pose, c, d, s, tint); tri(out, pose, c, s, r, tint);
        tri(out, pose, d, a, p, tint); tri(out, pose, d, p, s, tint);
    }

    private static void boxEdges(VertexConsumer out, PoseStack pose, double edge, double alpha) {
        for (int side = -1; side <= 1; side += 2) {
            for (int other = -1; other <= 1; other += 2) {
                double a = side * edge, b = other * edge;
                boundaryEdge(out, pose, new Vec3(-edge, a, b), new Vec3(edge, a, b), alpha);
                boundaryEdge(out, pose, new Vec3(a, -edge, b), new Vec3(a, edge, b), alpha);
                boundaryEdge(out, pose, new Vec3(a, b, -edge), new Vec3(a, b, edge), alpha);
            }
        }
    }

    private static void boundaryEdge(VertexConsumer out, PoseStack pose, Vec3 from, Vec3 to, double alpha) {
        line(out, pose, from, to, .012, color(alpha * .25, PLASMA));
        int corners = color(alpha * .66, PLASMA);
        line(out, pose, from, from.lerp(to, .12), .038, corners);
        line(out, pose, from.lerp(to, .88), to, .038, corners);
    }

    private static void crystal(VertexConsumer out, PoseStack pose, Vec3 center, double size, int tint) {
        Vec3 top = center.add(0, size, 0), bottom = center.add(0, -size, 0);
        Vec3 p = center.add(size, 0, 0), q = center.add(0, 0, size);
        Vec3 r = center.add(-size, 0, 0), s = center.add(0, 0, -size);
        tri(out, pose, top, p, q, tint); tri(out, pose, bottom, q, p, tint);
        tri(out, pose, top, q, r, tint); tri(out, pose, bottom, r, q, tint);
        tri(out, pose, top, r, s, tint); tri(out, pose, bottom, s, r, tint);
        tri(out, pose, top, s, p, tint); tri(out, pose, bottom, p, s, tint);
    }

    private static void drawSphere(VertexConsumer out, PoseStack pose, double radius, double alpha,
                                   Face[] faces, boolean solid, int tint) {
        pose.pushPose();
        pose.scale((float) radius, (float) radius, (float) radius);
        for (Face face : faces) tri(out, pose, face.a, face.b, face.c, color(alpha, solid ? face.dye : tint));
        pose.popPose();
    }

    private static Face[] sphere(int columns, int rows) {
        var faces = new ArrayList<Face>(columns * rows * 2);
        for (int row = 0; row < rows; row++) {
            double bottom = Math.PI * (row / (double) rows - .5);
            double top = Math.PI * ((row + 1.0) / rows - .5);
            for (int col = 0; col < columns; col++) {
                double left = col * Math.TAU / columns, right = (col + 1) * Math.TAU / columns;
                Vec3 a = polar(bottom, left), b = polar(bottom, right), c = polar(top, right), d = polar(top, left);
                double strata = .5 + .5 * Math.sin(left * 3 + bottom * 6);
                int dye = mix(INK, AMETHYST, .08 + .38 * strata * strata * Math.abs(d.y));
                if (row > 0) faces.add(new Face(a, b, c, dye));
                if (row < rows - 1) faces.add(new Face(a, c, d, dye));
            }
        }
        return faces.toArray(Face[]::new);
    }

    private static Vec3 polar(double latitude, double angle) {
        double belt = Math.cos(latitude);
        return new Vec3(belt * Math.cos(angle), Math.sin(latitude), belt * Math.sin(angle));
    }

    private static int mix(int from, int to, double t) {
        return FastColor.ARGB32.lerp((float) t, from, to) & 0xffffff;
    }
}
