package com.bich.shenron.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * Reuses only Minecraft's baked dragon geometry. Animation is evaluated from
 * the shadow's age; neither a real dragon nor its flight-history/phase AI is needed.
 */
public final class LindverEnderDragonShadowModel {
    private final ModelPart root;
    private final ModelPart head;
    private final ModelPart neck;
    private final ModelPart body;
    private final ModelPart leftWing;
    private final ModelPart rightWing;

    public LindverEnderDragonShadowModel(ModelPart root) {
        this.root = root;
        head = root.getChild("head");
        neck = root.getChild("neck");
        body = root.getChild("body");
        leftWing = root.getChild("left_wing");
        rightWing = root.getChild("right_wing");
    }

    public void render(PoseStack poses, VertexConsumer vertices, int light, int color, float age) {
        root.getAllParts().forEach(ModelPart::resetPose);
        float phase = age * 0.5F;
        float wave = Mth.sin(phase);
        head.getChild("jaw").xRot = 0.16F + (wave + 1.0F) * 0.08F;
        body.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
        wing(leftWing, false, phase);
        wing(rightWing, true, phase);
        leftWing.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
        rightWing.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
        leg("left_front_leg", "left_front_leg_tip", "left_front_foot", 1.3F, -0.5F, wave, poses, vertices, light, color);
        leg("right_front_leg", "right_front_leg_tip", "right_front_foot", 1.3F, -0.5F, wave, poses, vertices, light, color);
        leg("left_hind_leg", "left_hind_leg_tip", "left_hind_foot", 1.0F, 0.5F, wave, poses, vertices, light, color);
        leg("right_hind_leg", "right_hind_leg_tip", "right_hind_foot", 1.0F, 0.5F, wave, poses, vertices, light, color);

        // Five overlapping neck segments and twelve tail segments preserve the full dragon silhouette.
        for (int i = 0; i < 5; i++) {
            neck.setPos(0.0F, 20.0F + Mth.sin(phase - i * 0.45F) * 0.9F, -12.0F - i * 10.0F);
            neck.setRotation(Mth.sin(phase - i * 0.45F) * 0.025F, 0.0F, 0.0F);
            neck.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
        }
        head.setPos(0.0F, 20.0F + Mth.sin(phase - 2.25F) * 0.9F, -62.0F);
        head.setRotation(Mth.sin(phase - 2.25F) * 0.025F, 0.0F, 0.0F);
        head.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
        for (int i = 0; i < 12; i++) {
            float sway = Mth.sin(phase * 0.45F + i * 0.4F);
            neck.setPos(sway * i * 0.25F, 10.0F + Mth.cos(phase * 0.45F + i * 0.4F) * i * 0.1F,
                    60.0F + i * 10.0F);
            neck.setRotation(sway * 0.025F, Mth.PI + sway * 0.04F, 0.0F);
            neck.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
        }
    }

    private static void wing(ModelPart wing, boolean right, float phase) {
        float side = right ? -1.0F : 1.0F;
        wing.setRotation(0.125F - Mth.cos(phase) * 0.2F, -0.25F * side,
                -(Mth.sin(phase) + 0.125F) * 0.8F * side);
        wing.getChild(right ? "right_wing_tip" : "left_wing_tip").zRot =
                (Mth.sin(phase + 2.0F) + 0.5F) * 0.75F * side;
    }

    private void leg(String name, String tipName, String footName, float hip, float knee, float wave,
                     PoseStack poses, VertexConsumer vertices, int light, int color) {
        ModelPart leg = root.getChild(name);
        ModelPart tip = leg.getChild(tipName);
        leg.xRot = hip + wave * 0.08F;
        tip.xRot = knee - wave * 0.06F;
        tip.getChild(footName).xRot = 0.75F + wave * 0.04F;
        leg.render(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
    }
}
