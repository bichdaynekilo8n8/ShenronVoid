package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.animation.ShenronSovereignDeathPose;
import com.bich.shenron.client.renderer.LastCovenantVisuals;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.UUID;

/** Samples final bone transforms relative to the original dispatcher pose. */
public final class LastCovenantActorLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final Matrix4f inverse = new Matrix4f();
    private UUID actor;
    private Vec3 feet;
    private float age;

    public LastCovenantActorLayer(GeoRenderer<ShenronBossEntity> renderer) { super(renderer); }

    public void begin(ShenronBossEntity boss, PoseStack pose, float partial, Vec3 origin) {
        actor = null;
        if (!CinematicRenderPipeline.mainView() || boss.isShadowClone() || boss.isPhase5Mirror()
                || !(boss.isDeathCharging() || boss.isDeathCinematic() || boss.isDeathLanding())) return;
        actor = boss.getUUID();
        feet = origin;
        inverse.set(pose.last().pose()).invert();
        age = boss.isLastCovenant() ? ShenronSovereignDeathPose.time(boss, partial)
                : (boss.isDeathCharging() ? boss.getDeathChargeTicks() : boss.getDeathCinematicTicks()) + partial;
        LastCovenantVisuals.track(boss, feet, age);
    }

    @Override
    public void renderForBone(PoseStack pose, ShenronBossEntity boss, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
        if (!boss.getUUID().equals(actor)) return;
        String name = bone.getName();
        switch (name) {
            case "sovereign_core", "sovereign_eye_left", "sovereign_eye_right", "chest", "head",
                 "void_armor_crown", "death_xp_origin", "right_hand", "left_hand", "right_foot", "left_foot", "giant_sword_grip" -> {
                var model = new Matrix4f(inverse).mul(pose.last().pose())
                        .translate(bone.getPivotX() / 16, bone.getPivotY() / 16, bone.getPivotZ() / 16);
                var v = model.getTranslation(new Vector3f());
                model.setTranslation((float) (feet.x + v.x), (float) (feet.y + v.y), (float) (feet.z + v.z));
                if (name.equals("giant_sword_grip"))
                    model.translate(.06F, 0, .075F).rotateX((float) Math.PI).rotateY(.21F).scale(.83F);
                LastCovenantVisuals.bone((ClientLevel) boss.level(), actor, name, model, age);
            }
        }
    }
}
