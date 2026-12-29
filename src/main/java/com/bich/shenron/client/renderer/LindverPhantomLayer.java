package com.bich.shenron.client.renderer;

import com.bich.shenron.client.renderer.layer.DeferredBoneRender;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.Arrays;
import java.util.Set;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** Uses Lindver's posed bones for emissive details and native strike trails. */
final class LindverPhantomLayer extends GeoRenderLayer<LindverEntity> {
    private static final int WHITE = 0xf1e2ff;
    private static final Set<String> BODY = Set.of("Head", "Horn", "UpperBody", "UpBody", "RightArm", "LeftArm",
            "RightLeg", "LeftLeg", "LeftClaw_Mid_1", "RightHand", "Tail",
            "Left_Wing_1", "Left_Wing_2", "Left_Wing_3", "Left_Wing_4", "Left_Wing_5",
            "Right_Wing_1", "Right_Wing_2", "Right_Wing_3", "Right_Wing_4", "Right_Wing_5");
    private final DeferredBoneRender deferred;
    private final Matrix4f inverse = new Matrix4f();
    private final SilhouetteRecorder recorder = new SilhouetteRecorder(inverse);
    private LindverEntity actor;
    private LindverPhantomRenderer.Track track;
    private Vec3 origin;
    private double time, glow;
    private boolean dive, frenzy, impale, aerial, attack, near;

    LindverPhantomLayer(GeoRenderer<LindverEntity> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }

    void begin(LindverEntity entity, float partial, PoseStack pose) {
        actor = null;
        dive = frenzy = impale = aerial = false;
        if (!CinematicRenderPipeline.mainView()) return;
        if (entity.isInvisible() || !entity.isAlive()) return;
        origin = entity.getPosition(partial);
        if (!LindverPhantomRenderer.applies(entity)) {
            dive = LindverDiveSlamRenderer.capturePose(entity, origin);
            frenzy = !dive && LindverClawFrenzyRenderer.capturePose(entity, partial);
            impale = !dive && !frenzy && LindverImpaleRenderer.capturePose(entity, origin, partial);
            aerial = !dive && !frenzy && !impale && LindverAerialAssaultRenderer.capturePose(entity, origin, partial);
            if (dive || frenzy || impale || aerial) {
                actor = entity;
                inverse.set(pose.last().pose()).invert();
                recorder.used = 0;
            }
            return;
        }
        track = LindverPhantomRenderer.observe(entity, origin, partial);
        if (track == null) return;
        actor = entity;
        time = LindverPhantomRenderer.time(partial);
        attack = entity.isCombatAnimationActive();
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        near = camera.distanceToSqr(origin) < 36 * 36;
        inverse.set(pose.last().pose()).invert();
        double strike = Math.max(0, 1 - (time - track.accent) / 5);
        glow = LindverPhantomRenderer.appearance(entity, partial) * Math.clamp(
                .68 + .11 * Math.sin(time * .22) + (attack ? .19 : 0) + .32 * strike, 0, 1);
    }

    void finish() {
        if (actor != null && dive && recorder.used > 0)
            LindverDiveSlamRenderer.pose(actor, origin, Arrays.copyOf(recorder.points, recorder.used));
        if (actor != null && frenzy && recorder.used > 0)
            LindverClawFrenzyRenderer.pose(actor, origin, Arrays.copyOf(recorder.points, recorder.used));
        if (actor != null && impale && recorder.used > 0)
            LindverImpaleRenderer.pose(actor, origin, Arrays.copyOf(recorder.points, recorder.used));
        if (actor != null && aerial && recorder.used > 0)
            LindverAerialAssaultRenderer.pose(actor, origin, Arrays.copyOf(recorder.points, recorder.used));
        actor = null;
    }

    @Override
    public void renderForBone(PoseStack pose, LindverEntity entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (actor != entity || bone.isHidden()) return;
        String name = bone.getName();
        if ((dive || frenzy || impale || aerial) && BODY.contains(name))
            getRenderer().renderCubesOfBone(pose, bone, recorder, light, overlay, -1);
        if (dive || frenzy || impale || aerial) return;
        if (name.equals("ysmGlow_LeftEye_Iris") || name.equals("ysmGlow_RightEye_Iris")) {
            double strength = glow;
            deferred.enqueue(pose, stack -> {
                var material = CinematicMaterials.glow(getRenderer().getTextureLocation(entity));
                getRenderer().renderCubesOfBone(stack, bone, buffers.getBuffer(material), CinematicMaterials.emissiveLight(),
                        OverlayTexture.NO_OVERLAY, color(strength, WHITE));
            });
        }
        boolean useGenericTrail = attack && near && !LindverImpaleRenderer.isImpalePose(entity.getLateSkillPose());
        boolean blade = useGenericTrail && name.equals(LindverWeaponDefinition.ROOT_BONE);
        boolean claw = useGenericTrail && entity.getClawStage() == 0 && name.equals("LeftClaw_Root");
        if (!blade && !claw) return;
        pose.pushPose();
        try {
            RenderUtil.translateToPivotPoint(pose, bone);
            Vec3 tip = blade ? point(pose, 0, (float) LindverWeaponDefinition.NATIVE_TIP, 0)
                    : point(pose, .06F, -.52F, 0);
            track.edge(blade ? track.blade : track.claw, new LindverPhantomRenderer.Edge(origin, tip, time));
        } finally {
            pose.popPose();
        }
    }

    private Vec3 point(PoseStack pose, float x, float y, float z) {
        var vector = pose.last().pose().transformPosition(x, y, z, new Vector3f());
        inverse.transformPosition(vector);
        return origin.add(vector.x, vector.y, vector.z);
    }

    private static final class SilhouetteRecorder implements VertexConsumer {
        private final Matrix4f inverse;
        private final Vector3f position = new Vector3f();
        private final float[] points = new float[3072 * 3];
        private int used;

        SilhouetteRecorder(Matrix4f inverse) { this.inverse = inverse; }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if (used < points.length) {
                inverse.transformPosition(x, y, z, position);
                points[used++] = position.x;
                points[used++] = position.y;
                points[used++] = position.z;
            }
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
