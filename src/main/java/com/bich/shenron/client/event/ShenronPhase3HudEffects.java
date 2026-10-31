package com.bich.shenron.client.event;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** Client-only Phase 3 effects; does not change either boss bar's gameplay values. */
final class ShenronPhase3HudEffects {
    private ShenronPhase3HudEffects() {
    }

    /** Coordinates describe the two actual fill rails, not the full texture rectangle. */
    static void render(GuiGraphics graphics, int hpLeft, int hpTop, int hpRight,
                       int hpBottom, int shieldLeft, int shieldRight, int shieldY,
                       double seconds) {
        if (hpRight <= hpLeft || shieldRight <= shieldLeft) {
            return;
        }

        // The rapid double heartbeat reads as rage, but never stretches or
        // shakes the boss bar itself (and so won't obstruct the player's view).
        double heartbeat = Math.pow(Math.max(0.0D, Math.sin(seconds * 8.4D)), 5.0D);
        double afterbeat = Math.pow(Math.max(0.0D, Math.sin(seconds * 8.4D - 1.05D)), 9.0D);
        int alpha = Mth.clamp((int) (58.0D + heartbeat * 85.0D + afterbeat * 45.0D), 0, 210);
        int innerColor = (alpha << 24) | 0xFF6385;
        int silverColor = ((alpha * 3 / 4) << 24) | 0xE9F9FF;

        // Hairline highlights are attached to the armor/HP rails. No solid
        // alpha-filled HUD rectangle, no texture-bleed or empty-bar illusion.
        graphics.fill(hpLeft, hpTop - 2, hpRight, hpTop - 1, innerColor);
        graphics.fill(hpLeft, hpBottom - 1, hpRight, hpBottom, silverColor);
        graphics.fill(shieldLeft, shieldY, shieldRight, shieldY + 1, silverColor);
        graphics.fill(shieldLeft, shieldY + 2, shieldRight, shieldY + 3, innerColor);

        renderVanillaGlint(graphics, hpLeft, hpTop, hpRight, hpBottom,
                shieldLeft, shieldRight, shieldY);

        // Sharp zigzag arcs and moving silver highlights stay within a tiny
        // envelope around the bars; nothing is spawned in the 3D world.
        renderLightning(graphics, hpLeft, hpTop, hpRight, shieldLeft,
                shieldRight, shieldY, seconds);
        renderRageSweep(graphics, hpLeft, hpRight, hpTop - 1, seconds, 0.0D);
        renderRageSweep(graphics, shieldLeft, shieldRight, shieldY + 2,
                seconds, 0.47D);
    }

    /**
     * RenderType.glint() is Minecraft's *real* animated enchanted-item glint
     * texture/shader, not a hand-painted purple gradient. Its POSITION_TEX
     * vertices are limited to the rail edges, so transparent artwork stays
     * transparent and there can be no black bounding square.
     */
    private static void renderVanillaGlint(GuiGraphics graphics, int hpLeft,
                                          int hpTop, int hpRight, int hpBottom,
                                          int shieldLeft, int shieldRight,
                                          int shieldY) {
        graphics.flush(); // Existing textured boss bar must be drawn first.
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer glint = graphics.bufferSource().getBuffer(RenderType.glint());

        // Two thin glint outlines. Scale UVs to repeat the vanilla pattern
        // along the whole bar rather than stretching it into one blurry line.
        addGlintQuad(glint, pose, hpLeft, hpTop - 2, hpRight, hpTop);
        addGlintQuad(glint, pose, hpLeft, hpBottom - 1, hpRight, hpBottom);
        addGlintQuad(glint, pose, hpLeft - 1, hpTop - 1, hpLeft + 1, hpBottom + 1);
        addGlintQuad(glint, pose, hpRight - 1, hpTop - 1, hpRight + 1, hpBottom + 1);

        addGlintQuad(glint, pose, shieldLeft, shieldY, shieldRight, shieldY + 2);
        addGlintQuad(glint, pose, shieldLeft, shieldY + 2, shieldRight, shieldY + 4);
        addGlintQuad(glint, pose, shieldLeft - 1, shieldY - 1, shieldLeft + 1, shieldY + 4);
        addGlintQuad(glint, pose, shieldRight - 1, shieldY - 1, shieldRight + 1, shieldY + 4);

        graphics.flush(); // Keep vanilla glint beneath the lightning cores.
    }

    private static void addGlintQuad(VertexConsumer vertex, Matrix4f pose,
                                     int left, int top, int right, int bottom) {
        if (right <= left || bottom <= top) {
            return;
        }
        float u0 = left / 16.0F;
        float v0 = top / 16.0F;
        float u1 = right / 16.0F;
        float v1 = bottom / 16.0F;
        vertex.addVertex(pose, left, bottom, 0.0F).setUv(u0, v1);
        vertex.addVertex(pose, right, bottom, 0.0F).setUv(u1, v1);
        vertex.addVertex(pose, right, top, 0.0F).setUv(u1, v0);
        vertex.addVertex(pose, left, top, 0.0F).setUv(u0, v0);
    }

    private static void renderLightning(GuiGraphics graphics, int hpLeft,
                                        int hpTop, int hpRight, int shieldLeft,
                                        int shieldRight, int shieldY,
                                        double seconds) {
        long frame = (long) Math.floor(seconds * 7.0D);

        for (int rail = 0; rail < 2; rail++) {
            int left = rail == 0 ? hpLeft : shieldLeft;
            int right = rail == 0 ? hpRight : shieldRight;
            if (right - left < 32) {
                continue;
            }
            int baseY = rail == 0 ? hpTop - 3 : shieldY + 4;
            int range = Math.max(1, right - left - 28);

            for (int bolt = 0; bolt < 3; bolt++) {
                int seed = mix((int) frame * 113 + rail * 1009 + bolt * 463);
                if ((seed & 7) == 0) {
                    continue; // A deliberately irregular electric flicker.
                }
                int startX = left + 4 + Math.floorMod(seed >>> 4, range);
                int x = startX;
                int y = baseY;
                int hot = 150 + ((seed >>> 13) & 63);
                int color = (hot << 24) | 0xF4FFFF;
                int halo = ((hot / 3) << 24) | 0x8FD7FF;

                for (int segment = 0; segment < 5; segment++) {
                    int x2 = Math.min(right - 2, x + 2 + (mix(seed + segment * 23) & 3));
                    int wiggle = Math.floorMod(mix(seed ^ (segment * 71)), 5) - 2;
                    int y2 = baseY + wiggle;
                    pixelLine(graphics, x, y + 1, x2, y2 + 1, halo);
                    pixelLine(graphics, x, y, x2, y2, color);
                    x = x2;
                    y = y2;
                }
                if ((seed & 3) == 1) {
                    graphics.fill(x, y - 1, x + 1, y + 2, 0xEFFFFFFF);
                }
            }
        }

        // Vertical arcs briefly climb each of the two outer wing tips.
        if ((frame & 1L) == 0L) {
            int tipY = hpTop - 3;
            pixelLine(graphics, hpLeft - 4, tipY + 6, hpLeft - 7, tipY + 2, 0xB0F2FAFF);
            pixelLine(graphics, hpRight + 3, tipY + 5, hpRight + 6, tipY + 1, 0xB0F2FAFF);
        }
    }

    private static void renderRageSweep(GuiGraphics graphics, int left,
                                         int right, int y, double seconds,
                                         double phase) {
        int length = right - left;
        if (length < 2) {
            return;
        }
        double fraction = (seconds * 0.34D + phase) % 1.0D;
        int center = left + (int) (fraction * length);
        for (int delta = -7; delta <= 7; delta++) {
            int px = center + delta;
            if (px < left || px >= right) {
                continue;
            }
            int strength = 120 - Math.abs(delta) * 15;
            if (strength > 0) {
                graphics.fill(px, y, px + 1, y + 1,
                        (strength << 24) | 0xFFFFFF);
            }
        }
    }

    private static void pixelLine(GuiGraphics graphics, int x0, int y0,
                                  int x1, int y1, int color) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        if (steps == 0) {
            graphics.fill(x0, y0, x0 + 1, y0 + 1, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = x0 + (x1 - x0) * i / steps;
            int y = y0 + (y1 - y0) * i / steps;
            graphics.fill(x, y, x + 1, y + 1, color);
        }
    }

    private static int mix(int value) {
        value ^= value >>> 16;
        value *= 0x7feb352d;
        value ^= value >>> 15;
        value *= 0x846ca68b;
        return value ^ (value >>> 16);
    }
}
