package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.CovenantSwordRenderer;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Samples the final animated pose in the normal entity pass. */
public final class CovenantGripLayer extends GeoRenderLayer<ShenronBossEntity> {
    private static final Map<String, Vec3> POINTS = new HashMap<>();
    private static UUID owner;
    private final Matrix4f inverse = new Matrix4f();
    private Vec3 origin;

    public CovenantGripLayer(GeoRenderer<ShenronBossEntity> renderer) {
        super(renderer);
    }

    public static void beginFrame() {
        owner = null;
        POINTS.clear();
    }

    public void begin(ShenronBossEntity boss, PoseStack pose, float partial, Vec3 renderOffset) {
        origin = null;
        if (!CinematicRenderPipeline.mainView() || !boss.isCovenantSummoning()) return;
        owner = boss.getUUID();
        inverse.set(pose.last().pose()).invert();
        origin = boss.getPosition(partial).add(renderOffset);
    }

    public static Vec3 point(UUID actor, String bone) {
        return actor.equals(owner) ? POINTS.get(bone) : null;
    }

    @Override
    public void renderForBone(PoseStack pose, ShenronBossEntity boss, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (!CinematicRenderPipeline.mainView()) return;
        CovenantSwordRenderer.captureGrip(boss, pose, bone, partial);
        if (origin == null || !boss.getUUID().equals(owner)) return;
        String name = bone.getName();
        switch (name) {
            case "right_foot", "left_foot", "right_shoulder", "left_shoulder", "left_hand",
                 "giant_sword_grip", "covenant_eye_left", "covenant_eye_right" -> {
                var point = pose.last().pose().transformPosition(bone.getPivotX() / 16,
                        bone.getPivotY() / 16, bone.getPivotZ() / 16, new Vector3f());
                inverse.transformPosition(point);
                POINTS.put(name, origin.add(point.x, point.y, point.z));
            }
        }
    }
}
