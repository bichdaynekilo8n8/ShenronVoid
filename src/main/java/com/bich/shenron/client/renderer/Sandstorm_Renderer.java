package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.Sandstorm_Animation;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/** Four silver helixes; requires no missing Cataclysm model or Lionfish API. */
public final class Sandstorm_Renderer extends EntityRenderer<ShenronSilverTornadoEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/sandstorm_silver.png");
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final int HEIGHT_STEPS = 56;
    private static final float HEIGHT = 7.4F;

    public Sandstorm_Renderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public void render(ShenronSilverTornadoEntity tornado, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int light) {
        float age = tornado.tickCount + partialTick;
        float visible = Sandstorm_Animation.visibility(age, ShenronSilverTornadoEntity.DURATION_TICKS);
        if (visible <= 0.0F) return;
        poseStack.pushPose();
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
        Matrix4f position = poseStack.last().pose();
        for (int strand = 0; strand < 4; strand++) {
            double base = Sandstorm_Animation.rotation(age, strand);
            float rise = Sandstorm_Animation.rise(age, strand);
            int alpha = Math.round(176.0F * visible * (strand % 2 == 0 ? 1.0F : 0.83F));
            for (int i = 0; i < HEIGHT_STEPS; i++) {
                float h0 = i / (float) HEIGHT_STEPS;
                float h1 = (i + 1) / (float) HEIGHT_STEPS;
                drawRibbon(consumer, position, base, h0, h1, visible, rise, strand, alpha);
            }
        }
        poseStack.popPose();
        super.render(tornado, yaw, partialTick, poseStack, buffers, light);
    }

    private static void drawRibbon(VertexConsumer consumer, Matrix4f pose,
                                   double rotation, float h0, float h1,
                                   float visible, float rise, int strand, int alpha) {
        double theta0 = rotation + h0 * Math.PI * 5.3D + Math.sin(h0 * 8.0D) * 0.16D;
        double theta1 = rotation + h1 * Math.PI * 5.3D + Math.sin(h1 * 8.0D) * 0.16D;
        float r0 = (0.55F + 1.52F * h0) * visible;
        float r1 = (0.55F + 1.52F * h1) * visible;
        float y0 = (h0 * HEIGHT + rise) * visible;
        float y1 = (h1 * HEIGHT + rise) * visible;
        float width0 = (0.41F + 0.21F * h0) * visible;
        float width1 = (0.41F + 0.21F * h1) * visible;
        float x00 = (float) (Math.cos(theta0) * (r0 - width0));
        float z00 = (float) (Math.sin(theta0) * (r0 - width0));
        float x01 = (float) (Math.cos(theta0) * (r0 + width0));
        float z01 = (float) (Math.sin(theta0) * (r0 + width0));
        float x10 = (float) (Math.cos(theta1) * (r1 - width1));
        float z10 = (float) (Math.sin(theta1) * (r1 - width1));
        float x11 = (float) (Math.cos(theta1) * (r1 + width1));
        float z11 = (float) (Math.sin(theta1) * (r1 + width1));
        float u0 = (strand & 1) * 0.5F;
        float u1 = u0 + 0.5F;
        float v0 = (strand >> 1) * 0.5F + h0 * 0.5F;
        float v1 = (strand >> 1) * 0.5F + h1 * 0.5F;
        vertex(consumer, pose, x00, y0, z00, u0, v0, alpha);
        vertex(consumer, pose, x10, y1, z10, u0, v1, alpha);
        vertex(consumer, pose, x11, y1, z11, u1, v1, alpha);
        vertex(consumer, pose, x01, y0, z01, u1, v0, alpha);
        vertex(consumer, pose, x01, y0, z01, u1, v0, alpha);
        vertex(consumer, pose, x11, y1, z11, u1, v1, alpha);
        vertex(consumer, pose, x10, y1, z10, u0, v1, alpha);
        vertex(consumer, pose, x00, y0, z00, u0, v0, alpha);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose,
                               float x, float y, float z, float u, float v, int alpha) {
        consumer.addVertex(pose, x, y, z)
                .setColor(237, 244, 255, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0.0F, 1.0F, 0.0F);
    }

    @Override
    public ResourceLocation getTextureLocation(ShenronSilverTornadoEntity tornado) { return TEXTURE; }
}
