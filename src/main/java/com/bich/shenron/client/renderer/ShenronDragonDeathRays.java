package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Quaternionf;

/**
 * White/silver counterpart to the vanilla Ender Dragon's death rays.
 * Uses Minecraft's own dragonRays and dragonRaysDepth render types.
 * No RenderSystem state is modified or leaked into other GUI/entity passes.
 */
public final class ShenronDragonDeathRays {
    private static final float TAU = (float) (Math.PI * 2.0D);

    private ShenronDragonDeathRays() {
    }

    public static void render(PoseStack poseStack, MultiBufferSource buffers,
                              float deathTicks) {
        // No bright rays during the fall, rest, or ascent. Rays awaken only
        // when the body has reached its highest point at tick 300 (15 seconds).
        float progress = Mth.clamp((deathTicks - 300.0F) / 100.0F, 0.0F, 1.0F);
        if (progress <= 0.02F || progress >= 1.0F) return;

        poseStack.pushPose();
        // The death pose centers the horizontal torso on the entity origin.
        // Rays must NOT use standing-height offsets when the model is prone.
        renderTriangles(poseStack, buffers.getBuffer(RenderType.dragonRays()), progress);
        renderTriangles(poseStack, buffers.getBuffer(RenderType.dragonRaysDepth()), progress);
        poseStack.popPose();
    }

    private static void renderTriangles(PoseStack poseStack, VertexConsumer consumer,
                                        float progress) {
        RandomSource random = RandomSource.create(97631L);
        Quaternionf rotation = new Quaternionf();
        float fade = 1.0F - Mth.clamp((progress - 0.82F) / 0.18F, 0.0F, 1.0F);
        int originColor = (Mth.clamp(Math.round(255.0F * fade), 0, 255) << 24)
                | 0xF6FAFF;
        int edgeColor = 0x00DCEBFF;
        int rays = Mth.floor((progress + progress * progress) * 26.0F);

        for (int i = 0; i < rays; i++) {
            poseStack.pushPose();
            rotation.rotationXYZ(random.nextFloat() * TAU,
                            random.nextFloat() * TAU,
                            random.nextFloat() * TAU)
                    .rotateXYZ(random.nextFloat() * TAU,
                            random.nextFloat() * TAU,
                            random.nextFloat() * TAU + progress * TAU);
            poseStack.mulPose(rotation);

            float length = (1.7F + random.nextFloat() * 5.0F)
                    * (0.65F + progress * 0.8F);
            float width = (0.18F + random.nextFloat() * 0.65F)
                    * (0.65F + progress * 0.65F);

            // Each ray is a three-sided tapered spike, bright at the boss
            // and transparent at the tip. All three faces share one origin.
            for (int side = 0; side < 3; side++) {
                float angleA = side * TAU / 3.0F;
                float angleB = (side + 1) * TAU / 3.0F;
                PoseStack.Pose currentPose = poseStack.last();
                consumer.addVertex(currentPose, 0.0F, 0.0F, 0.0F)
                        .setColor(originColor);
                consumer.addVertex(currentPose,
                                Mth.cos(angleA) * width, length,
                                Mth.sin(angleA) * width)
                        .setColor(edgeColor);
                consumer.addVertex(currentPose,
                                Mth.cos(angleB) * width, length,
                                Mth.sin(angleB) * width)
                        .setColor(edgeColor);
            }
            poseStack.popPose();
        }
    }
}
