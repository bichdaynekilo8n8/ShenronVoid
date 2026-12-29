package com.bich.shenron.hud.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import static com.bich.shenron.hud.client.HudSprites.*;

/** One texture batch per bar. Crops are done in UV space and never touch a parent scissor. */
public final class HudBatch implements AutoCloseable {
    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/gui/shenron_bossbar/boss_fx.png");
    private final GuiGraphics gui;
    private Matrix4f pose;
    private final ShaderInstance previous = RenderSystem.getShader();
    private final int texture = RenderSystem.getShaderTexture(0);
    private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
    private final int src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
            srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
    private final float r, g, b, a;
    private BufferBuilder batch;
    public float opacity = 1;
    public float clipLeft = -16, clipRight = 200;
    public final int particleLimit;

    public HudBatch(GuiGraphics gui, float x, float y, float scale, int limit) {
        this.gui = gui;
        particleLimit = limit;
        float[] rgba = RenderSystem.getShaderColor();
        r = rgba[0]; g = rgba[1]; b = rgba[2]; a = rgba[3];
        gui.flush();
        gui.pose().pushPose();
        gui.pose().translate(x, y, 0);
        gui.pose().scale(scale, scale, 1);
        pose = gui.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    public void flush() {
        if (batch == null) return;
        var out = batch;
        batch = null;
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, ATLAS);
        BufferUploader.drawWithShader(out.buildOrThrow());
    }

    /** Return to absolute GUI coordinates before drawing the unscaled name and timer. */
    public void finishSprites() {
        flush();
        gui.pose().popPose();
        pose = null;
    }

    @Override public void close() {
        try { flush(); }
        finally {
            if (pose != null) gui.pose().popPose();
            RenderSystem.setShaderColor(r, g, b, a);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> previous);
            RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        }
    }

    public void sprite(Sprite s, float x, float y, float w, float h, int rgb, float alpha) {
        region(s, x, y, w, h, rgb, alpha, x, x+w, 0, 1);
    }
    public void center(Sprite s, float x, float y, float w, float h, int rgb, float alpha) {
        sprite(s, x-w/2, y-h/2, w, h, rgb, alpha);
    }
    public void crop(Sprite s, float x, float y, float w, float h, int rgb, float alpha, float lo, float hi) {
        region(s, x, y, w, h, rgb, alpha, lo, hi, 0, 1);
    }
    public void flow(float left, float right, float y, float height, float end, double time, int color, float alpha) {
        float u = (float)(time - Math.floor(time)) * .5f;
        region(FLOW, left, y, right-left, height, color, alpha, left, end, u, .5f);
    }
    private void region(Sprite s, float x, float y, float w, float h, int rgb, float alpha,
                        float lo, float hi, float offset, float span) {
        lo = Math.max(x, Math.max(clipLeft, lo));
        hi = Math.min(x+w, Math.min(clipRight, hi));
        int opacityByte = Math.min(255, Math.round(255*alpha*opacity));
        if (hi <= lo || h <= 0 || opacityByte <= 0) return;
        if (batch == null) batch = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float u0 = (s.x() + s.w()*(offset + span*(lo-x)/w))/2048f;
        float u1 = (s.x() + s.w()*(offset + span*(hi-x)/w))/2048f;
        float v0 = s.y()/2048f, v1 = (s.y()+s.h())/2048f;
        int tint = (rgb & 0xffffff) | opacityByte << 24;
        batch.addVertex(pose, lo, y+h, 0).setUv(u0, v1).setColor(tint);
        batch.addVertex(pose, hi, y+h, 0).setUv(u1, v1).setColor(tint);
        batch.addVertex(pose, hi, y, 0).setUv(u1, v0).setColor(tint);
        batch.addVertex(pose, lo, y, 0).setUv(u0, v0).setColor(tint);
    }

    public void wing(int side, float tilt, float alpha, float energy, double time, int tint) {
        float pivot = side == 0 ? 179*184f/1085 : 908*184f/1085;
        float width = WING[side].w()*184f/1085;
        float x = side == 0 ? 0 : pivot;
        gui.pose().pushPose();
        try {
            pose = gui.pose().last().pose();
            // Mutate the current transform only inside this wing's local scope.
            pose.translate(pivot, 23, 0).rotateZ(tilt).translate(-pivot, -23, 0);
            sprite(WING[side], x, 10, width, 28, 0xffffff, alpha);
            float frame = (float)(time % 4);
            int first = (int)frame;
            for (int i = 0; i < 2; i++) {
                float weight = i == 0 ? 1-(frame-first) : frame-first;
                sprite(VEIN[side*4 + (first+i)%4], x, 10, width, 28, tint, weight*energy*alpha);
            }
        } finally {
            gui.pose().popPose();
            pose = gui.pose().last().pose();
        }
    }
}
