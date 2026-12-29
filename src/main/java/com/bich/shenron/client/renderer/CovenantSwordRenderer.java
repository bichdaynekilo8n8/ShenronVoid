package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.UUID;

import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** A world-space draw of the equipped sword's model and glowmask. */
public final class CovenantSwordRenderer {
    private static final SwordRenderer RENDERER = new SwordRenderer();
    private static final double TIP_Y = 62.0 / 16;
    // Include the pommel and a small allowance for the rotated model cubes.
    private static final double SWORD_LENGTH = TIP_Y + 10.0 / 16;
    private static final RenderType BLADE = RenderType.entityTranslucent(ShenronGiantSwordGeoModel.TEXTURE);
    private static final RenderType GLOW = RenderType.entityTranslucentEmissive(ShenronGiantSwordGeoModel.GLOW);
    private record Grip(UUID actor, Matrix4f transform) {}
    record Sample(UUID actor, Vec3 tip, Vec3 edge, Vec3 hilt) {}
    private static Sample sample;
    private static Grip grip;
    private static Grip departingGrip;

    private CovenantSwordRenderer() { }

    static void beginFrame() {
        grip = departingGrip = null;
        sample = null;
        com.bich.shenron.client.renderer.layer.CovenantGripLayer.beginFrame();
    }

    static Sample sample(UUID actor) {
        return sample != null && sample.actor().equals(actor) ? sample : null;
    }

    static Vec3 impactPoint() {
        var anchor = com.bich.shenron.world.altar.AltarEncounter.anchor();
        Vec3 tip = sample == null ? anchor : sample.tip();
        return new Vec3(tip.x, anchor.y + .036, tip.z);
    }

    public static void captureGrip(ShenronBossEntity boss, PoseStack pose, GeoBone bone, float partial) {
        boolean departing = boss.isLastCovenant() && boss.getDeathCinematicTicks() < 249;
        if (!"giant_sword_grip".equals(bone.getName()) || !departing
                && (!boss.isCovenantSummoning() || boss.covenantAge(partial) < GRIP_ALIGN)) return;
        pose.pushPose();
        RenderUtil.translateToPivotPoint(pose, bone);
        pose.translate(.06, 0, .075);
        pose.mulPose(Axis.XP.rotationDegrees(180));
        pose.mulPose(Axis.YP.rotationDegrees(12));
        pose.scale(.83F, .83F, .83F);
        var hand = new Grip(boss.getUUID(), new Matrix4f(pose.last().pose()));
        if (departing) departingGrip = hand;
        else grip = hand;
        pose.popPose();
    }

    static Vec3 departureHilt(Vec3 origin, Vec3 gate, float t, float yaw) {
        Vec3 planted = origin.add(Vec3.directionFromRotation(0, yaw).scale(.91)).add(0, 2.7, 0);
        float launch = ShenronDeathCinematic.smooth(t, ShenronDeathCinematic.SWORD, 291);
        return planted.lerp(gate.add(0, SovereignDeathStormRenderer.DEATH_RIFT_HEIGHT, 0), launch);
    }

    static void depart(PoseStack pose, MultiBufferSource.BufferSource buffers, UUID actor, Vec3 origin,
                       Vec3 gate, float t, float yaw, float partial, int light) {
        double alpha = ShenronDeathCinematic.smooth(t, 0, 24) * (1 - ShenronDeathCinematic.smooth(t, 285, 300));
        if (alpha <= 0) return;
        Grip held = departingGrip != null && departingGrip.actor().equals(actor) ? departingGrip : null;
        float freed = ShenronDeathCinematic.smooth(t, 200, 249);
        Vec3 hilt = departureHilt(origin, gate, t, yaw);
        float size = .83F + 7.17F * ShenronDeathCinematic.smooth(t, 216, 280);
        if (t >= ShenronDeathCinematic.SWORD) {
            RENDERER.portalClip.set(pose.last().pose(), gate.y + SovereignDeathStormRenderer.DEATH_RIFT_HEIGHT);
            RENDERER.clipping = true;
        }
        pose.pushPose();
        try {
            pose.translate(hilt.x, hilt.y, hilt.z);
            pose.mulPose(Axis.YP.rotationDegrees(yaw + 12 + freed * t * .12F));
            pose.mulPose(Axis.XP.rotationDegrees(180 * (1 - freed)));
            pose.scale(size, size, size);
            if (held != null && freed < 1) align(pose, held.transform(), 1 - freed);
            var baked = RENDERER.getGeoModel().getBakedModel(ShenronGiantSwordGeoModel.MODEL);
            draw(pose, buffers, baked, BLADE, partial, light, ShenronVfxGeometry.color(alpha, 0xF5EAFF));
            draw(pose, buffers, baked, GLOW, partial, LightTexture.FULL_BRIGHT,
                    ShenronVfxGeometry.color(alpha * .75 * CinematicMaterials.emission(), 0xDCEDFF));
        } finally {
            pose.popPose();
            RENDERER.clipping = false;
        }
    }

    static void render(PoseStack pose, MultiBufferSource.BufferSource buffers, UUID actor, double age, float partial, int light) {
        double opacity = envelope(age, 233, 255, SILENCE - 1, END);
        if (opacity <= 0) return;
        double tipHeight = swordContactHeight(age);
        if (age < RIFT + 31) return;
        var baked = RENDERER.getGeoModel().getBakedModel(ShenronGiantSwordGeoModel.MODEL);
        var tipBone = baked.getBone("covenant_sword_tip").orElse(null);
        double tipModelY = tipBone == null ? TIP_Y : tipBone.getPivotY() / 16.0;
        double weight = gripWeight(age);
        Grip hand = grip != null && grip.actor().equals(actor) ? grip : null;
        // An observer may cull or not yet track the actor. Keep the distant planted blade
        // until the pull, then let it disappear with the same timeline.
        if (hand == null) opacity *= 1 - weight;
        if (opacity <= 0) return;
        float size = (float) swordScale(age);
        boolean clipping = tipHeight + SWORD_LENGTH * size > PORTAL_HEIGHT;
        var inverse = new Matrix4f(pose.last().pose()).invert();
        if (clipping) RENDERER.portalClip.set(pose.last().pose(), PORTAL_HEIGHT);
        RENDERER.clipping = clipping;
        pose.pushPose();
        try {
            pose.translate(0, tipHeight, 0);
            pose.mulPose(Axis.YP.rotationDegrees(PLANTED_SWORD_YAW + (float) Math.max(0, tipHeight) * .73F));
            pose.mulPose(Axis.XP.rotationDegrees(180));
            double impactAge = Math.max(0, age - SWORD_IMPACT);
            double flex = .049 * Math.sin(impactAge * .88) * Math.exp(-impactAge / 5.8);
            pose.mulPose(Axis.ZP.rotation((float) flex));
            pose.scale(size, size, size);
            pose.translate(0, -tipModelY, 0);
            if (weight > 0 && hand != null) align(pose, hand.transform(), (float) weight);
            var modelToAnchor = inverse.mul(pose.last().pose());
            var anchor = com.bich.shenron.world.altar.AltarEncounter.anchor();
            Vec3 tip = socket(baked, "covenant_sword_tip", modelToAnchor, anchor);
            Vec3 edge = socket(baked, "covenant_sword_edge", modelToAnchor, anchor);
            Vec3 hilt = socket(baked, "covenant_sword_hilt", modelToAnchor, anchor);
            if (tip != null && edge != null && hilt != null) sample = new Sample(actor, tip, edge, hilt);
            draw(pose, buffers, baked, BLADE, partial, light, ShenronVfxGeometry.color(opacity, 0xFFFFFF));
            double pulse = .72 + .19 * Math.sin(age * .12);
            draw(pose, buffers, baked, GLOW, partial, LightTexture.FULL_BRIGHT,
                    ShenronVfxGeometry.color(opacity * pulse * CinematicMaterials.emission(), 0xDDE0EE));
        } finally {
            pose.popPose();
            RENDERER.clipping = false;
        }
    }

    private static Vec3 socket(BakedGeoModel model, String name, Matrix4f modelToAnchor, Vec3 anchor) {
        var bone = model.getBone(name).orElse(null);
        if (bone == null) return null;
        var pose = new PoseStack();
        attach(pose, bone);
        RenderUtil.translateToPivotPoint(pose, bone);
        var v = modelToAnchor.transformPosition(pose.last().pose().getTranslation(new Vector3f()));
        return anchor.add(v.x, v.y, v.z);
    }

    private static void attach(PoseStack pose, GeoBone bone) {
        if (bone.getParent() != null) attach(pose, bone.getParent());
        RenderUtil.translateMatrixToBone(pose, bone);
        RenderUtil.translateToPivotPoint(pose, bone);
        RenderUtil.rotateMatrixAroundBone(pose, bone);
        RenderUtil.scaleMatrixForBone(pose, bone);
        RenderUtil.translateAwayFromPivotPoint(pose, bone);
    }

    private static void align(PoseStack pose, Matrix4f hand, float weight) {
        Matrix4f planted = pose.last().pose();
        var position = planted.getTranslation(new Vector3f()).lerp(hand.getTranslation(new Vector3f()), weight);
        var rotation = planted.getUnnormalizedRotation(new Quaternionf())
                .slerp(hand.getUnnormalizedRotation(new Quaternionf()), weight);
        var size = planted.getScale(new Vector3f()).lerp(hand.getScale(new Vector3f()), weight);
        planted.translationRotateScale(position, rotation, size);
        pose.last().normal().set(rotation);
    }

    private static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, BakedGeoModel baked,
                             RenderType type, float partial, int light, int color) {
        var vertices = buffers.getBuffer(type);
        for (var bone : baked.topLevelBones())
            RENDERER.renderRecursively(pose, null, bone, type, buffers, vertices, true, partial,
                    light, OverlayTexture.NO_OVERLAY, color);
        buffers.endBatch(type);
    }

    private static final class SwordRenderer extends GeoObjectRenderer<ShenronGiantSwordEntity> {
        final PortalClip portalClip = new PortalClip();
        boolean clipping;

        SwordRenderer() { super(new ShenronGiantSwordGeoModel()); }

        @Override
        public void createVerticesOfQuad(GeoQuad quad, Matrix4f pose, Vector3f normal, VertexConsumer out,
                                         int light, int overlay, int color) {
            if (clipping) portalClip.emit(quad, pose, normal, out, light, overlay, color);
            else super.createVerticesOfQuad(quad, pose, normal, out, light, overlay, color);
        }
    }

    /** Clip the two emerging actors in their own draw passes, including the UVs at the cut. */
    static final class PortalClip {
        private final Matrix4f inverse = new Matrix4f();
        private final Vector4f plane = new Vector4f();
        private final Vertex[] original = {new Vertex(), new Vertex(), new Vertex(), new Vertex()};
        private final Vertex[] clipped = {new Vertex(), new Vertex(), new Vertex(), new Vertex(), new Vertex()};

        void set(Matrix4f frame, double height) {
            inverse.set(frame).invert();
            // The second row of the inverse yields the local Y of submitted vertices.
            plane.set(inverse.m01(), inverse.m11(), inverse.m21(), inverse.m31() - (float) height);
        }

        void emit(GeoQuad quad, Matrix4f pose, Vector3f normal, VertexConsumer out,
                  int light, int overlay, int color) {
            int inside = 0;
            var vertices = quad.vertices();
            for (int i = 0; i < original.length; i++) {
                Vertex v = original[i];
                var src = vertices[i];
                pose.transformPosition(src.position(), v.position);
                v.u = src.texU();
                v.v = src.texV();
                v.distance = plane.x * v.position.x + plane.y * v.position.y
                        + plane.z * v.position.z + plane.w;
                if (v.distance <= 0) inside++;
            }
            if (inside == 0) return;
            if (inside == 4) {
                for (Vertex v : original) v.emit(out, normal, light, overlay, color);
                return;
            }
            int count = 0;
            Vertex previous = original[3];
            for (Vertex next : original) {
                if ((previous.distance <= 0) != (next.distance <= 0))
                    clipped[count++].intersect(previous, next);
                if (next.distance <= 0) clipped[count++].copy(next);
                previous = next;
            }
            // GeckoLib's render types use QUADS. Repeat the last corner for a triangle.
            for (int i = 0; i < 4; i++)
                clipped[Math.min(i, count - 1)].emit(out, normal, light, overlay, color);
            if (count == 5) {
                clipped[0].emit(out, normal, light, overlay, color);
                clipped[3].emit(out, normal, light, overlay, color);
                clipped[4].emit(out, normal, light, overlay, color);
                clipped[4].emit(out, normal, light, overlay, color);
            }
        }

        private static final class Vertex {
            final Vector3f position = new Vector3f();
            float u, v, distance;

            void copy(Vertex from) {
                position.set(from.position);
                u = from.u;
                v = from.v;
            }

            void intersect(Vertex a, Vertex b) {
                float t = a.distance / (a.distance - b.distance);
                position.set(a.position).lerp(b.position, t);
                u = a.u + (b.u - a.u) * t;
                v = a.v + (b.v - a.v) * t;
            }

            void emit(VertexConsumer out, Vector3f normal, int light, int overlay, int color) {
                out.addVertex(position.x, position.y, position.z, color, u, v, overlay, light, normal.x, normal.y, normal.z);
            }
        }
    }
}
