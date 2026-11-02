package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.Sandstorm_Animation;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/** Abyssal Tempest: translucent cyan ribbons, a dark core and twin runic eyes. */
public final class Sandstorm_Renderer extends EntityRenderer<ShenronSilverTornadoEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/sandstorm_silver.png");
    private static final ResourceLocation RUNE_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/particle/shadow_clone_ring.png");
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final int HEIGHT_STEPS = 48;
    private static final float HEIGHT = 10.0F;

    public Sandstorm_Renderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public boolean shouldRender(ShenronSilverTornadoEntity tornado, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        double distanceSqr = cameraX * cameraX + cameraY * cameraY + cameraZ * cameraZ;
        // The ribbon is taller/wider than the visual entity's small hitbox.
        return tornado.shouldRenderAtSqrDistance(distanceSqr)
                && frustum.isVisible(tornado.getBoundingBox().inflate(1.9D, 2.5D, 1.9D));
    }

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
            int alpha = Math.round(164.0F * visible * (strand % 2 == 0 ? 1.0F : 0.85F));
            for (int i = 0; i < HEIGHT_STEPS; i++) {
                float h0 = i / (float) HEIGHT_STEPS;
                float h1 = (i + 1) / (float) HEIGHT_STEPS;
                drawRibbon(consumer, position, base, h0, h1, visible, rise, strand, alpha, false);
            }
        }
        // Two opposing, dimmer ribbons add a dark hollow eye without the
        // cost of rendering another 3D model or creating shadow entities.
        for (int strand = 0; strand < 2; strand++) {
            double base = -Sandstorm_Animation.rotation(age * 0.71F, strand);
            float rise = Sandstorm_Animation.rise(age, strand + 4);
            int alpha = Math.round(94.0F * visible);
            for (int i = 0; i < HEIGHT_STEPS; i++) {
                float h0 = i / (float) HEIGHT_STEPS;
                float h1 = (i + 1) / (float) HEIGHT_STEPS;
                drawRibbon(consumer, position, base, h0, h1, visible, rise, strand, alpha, true);
            }
        }
        // Two counter-rotating ground sigils mark the actual hazardous column,
        // instead of drawing a misleading 18-block-wide attack ring.
        VertexConsumer runes = buffers.getBuffer(RenderType.entityTranslucent(RUNE_TEXTURE));
        rune(runes, position, 2.86F * visible, 0.11F, age * 0.052F,
                Math.round(118.0F * visible));
        rune(runes, position, 2.37F * visible, 0.17F, -age * 0.076F,
                Math.round(67.0F * visible));
        poseStack.popPose();
        super.render(tornado, yaw, partialTick, poseStack, buffers, light);
    }

    private static void drawRibbon(VertexConsumer consumer, Matrix4f pose,
                                   double rotation, float h0, float h1,
                                   float visible, float rise, int strand, int alpha,
                                   boolean inner) {
        double twist = inner ? -Math.PI * 5.1D : Math.PI * 7.3D;
        double theta0 = rotation + h0 * twist + Math.sin(h0 * 9.0D + strand) * 0.14D;
        double theta1 = rotation + h1 * twist + Math.sin(h1 * 9.0D + strand) * 0.14D;
        float r0 = (inner ? 0.31F + 1.03F * h0 : 0.54F + 2.37F * h0) * visible;
        float r1 = (inner ? 0.31F + 1.03F * h1 : 0.54F + 2.37F * h1) * visible;
        float y0 = (h0 * HEIGHT + rise) * visible;
        float y1 = (h1 * HEIGHT + rise) * visible;
        float width0 = (inner ? 0.19F + 0.12F * h0 : 0.27F + 0.23F * h0) * visible;
        float width1 = (inner ? 0.19F + 0.12F * h1 : 0.27F + 0.23F * h1) * visible;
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
        vertex(consumer, pose, x00, y0, z00, u0, v0, alpha, inner);
        vertex(consumer, pose, x10, y1, z10, u0, v1, alpha, inner);
        vertex(consumer, pose, x11, y1, z11, u1, v1, alpha, inner);
        vertex(consumer, pose, x01, y0, z01, u1, v0, alpha, inner);
        vertex(consumer, pose, x01, y0, z01, u1, v0, alpha, inner);
        vertex(consumer, pose, x11, y1, z11, u1, v1, alpha, inner);
        vertex(consumer, pose, x10, y1, z10, u0, v1, alpha, inner);
        vertex(consumer, pose, x00, y0, z00, u0, v0, alpha, inner);
    }

    private static void rune(VertexConsumer consumer, Matrix4f pose,
                             float size, float y, float angle, int alpha) {
        if (size <= 0.01F || alpha <= 0) return;
        float c = (float) Math.cos(angle);
        float s = (float) Math.sin(angle);
        float ax = (-c + s) * size, az = (-s - c) * size;
        float bx = (-c - s) * size, bz = (-s + c) * size;
        float cx = (c - s) * size, cz = (s + c) * size;
        float dx = (c + s) * size, dz = (s - c) * size;
        vertex(consumer, pose, ax, y, az, 0, 0, alpha, false);
        vertex(consumer, pose, bx, y, bz, 0, 1, alpha, false);
        vertex(consumer, pose, cx, y, cz, 1, 1, alpha, false);
        vertex(consumer, pose, dx, y, dz, 1, 0, alpha, false);
        vertex(consumer, pose, dx, y, dz, 1, 0, alpha / 2, false);
        vertex(consumer, pose, cx, y, cz, 1, 1, alpha / 2, false);
        vertex(consumer, pose, bx, y, bz, 0, 1, alpha / 2, false);
        vertex(consumer, pose, ax, y, az, 0, 0, alpha / 2, false);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose,
                               float x, float y, float z, float u, float v,
                               int alpha, boolean inner) {
        consumer.addVertex(pose, x, y, z)
                .setColor(inner ? 32 : 124, inner ? 107 : 226,
                        inner ? 150 : 241, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0.0F, 1.0F, 0.0F);
    }

    @Override
    public ResourceLocation getTextureLocation(ShenronSilverTornadoEntity tornado) { return TEXTURE; }
}
