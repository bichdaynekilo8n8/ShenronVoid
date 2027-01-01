package com.bich.shenron.reborn.client;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import static com.bich.shenron.reborn.client.DragonHudState.*;

/** Reference space is 718 x 120, with the original jewel (362,65) on the GUI centre line. */
final class DragonHudRenderer {
    static final ResourceLocation ATLAS = ResourceLocation.parse("shenronvoid:textures/gui/dragon_hud.png");
    static final RenderType INK = RenderType.text(ATLAS);
    private static final float CENTRE = 362, LEFT = 106, RIGHT = 618;
    private static final Quaternionf tilt = new Quaternionf();
    private static final int WHITE = 0xffffff;
    private static final float TAU = (float)(Math.PI * 2);

    static void draw(GuiGraphics g, Component name, DragonHudState s, int top, float scale) {
        float alpha = smooth(s.entry * 2.3f) * (1 - smooth(s.exit));
        if (alpha < .015f) return;
        PoseStack pose = g.pose();
        float recoil = CovenantClientConfig.REALITY_SHAKE.get() ? s.damage * (1 - s.exit) : 0;
        float spread = 1 - s.entry + s.exit;
        pose.pushPose();
        try {
            pose.translate(g.guiWidth() / 2f, top + 60 * scale, 4);
            pose.scale(scale, scale, scale);
            pose.translate(-CENTRE + 2.5f * recoil * sin(s.age * 2.1f),
                    -60 + 1.45f * recoil * sin(s.age * 2.7f) - 6 * spread, 0);
            // Pivot from the back edge of the frame. The heads and jewel have independent pivots.
            pose.translate(CENTRE, 65, 0);
            pose.mulPose(tilt.rotationX(-.36f * spread));
            pose.translate(-CENTRE, -65, 0);
            var buffers = g.bufferSource();
            VertexConsumer out = buffers.getBuffer(INK);
            Matrix4f m = pose.last().pose();
            int purple = com.bich.shenron.hud.client.BossHudStyle.phaseAccent(mix(0xb663ff, 0xff305a, s.danger),
                    com.bich.shenron.client.renderer.SharedVfx.Profile.ETERNITY, s.phaseLight);
            frame(out, m, s, alpha, purple);
            meter(out, m, s, alpha, purple);
            motes(out, m, s, alpha, purple);
            crystal(out, m, s, alpha, purple);
            buffers.endBatch(INK);
            DragonHudHeads.render(pose, buffers, s, alpha);
            // Keep lettering on the same baseline as its plate during the depth transition.
            float textAlpha = alpha * smooth((s.entry - .15f) / .38f) * (1 - smooth((s.exit - .35f) * 2));
            if (textAlpha > .03f) {
                pose.translate(0, -67 * Math.tan(.36f * spread), 0);
                labels(g, name, s, textAlpha);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void frame(VertexConsumer out, Matrix4f m, DragonHudState s, float a, int purple) {
        float emerge = smooth(s.entry * 1.3f) * (1 - smooth(s.exit));
        glow(out, m, 362, 65, 4, 644, 98, purple, a * (.27f + .19f * s.light));
        float backing = a * smooth(s.entry * 1.8f) * (1 - smooth(s.exit));
        quad(out, m, 0, 4, 362, 116, 6, 140, 244, 321, 356, tint(WHITE, backing));
        quad(out, m, 362, 4, 724, 116, 6, 321, 244, 140, 356, tint(WHITE, backing));
        // First atlas row: reference frame. Third row: detached head, tail and original gem.
        if (emerge == 1) {
            quad(out, m, 0, 0, 718, 120, 7, 0, 0, 718, 120, tint(WHITE, a));
        } else {
            // A short, feathered reveal with unchanged UVs on both halves.
            for (int i = 0; i < 18; i++) {
                float x = 40 * i, end = Math.min(718, x + 40);
                float distance = Math.abs(x + 20 - CENTRE) / CENTRE;
                float opacity = smooth(1 + (emerge - 1) * (1 + distance * 1.25f));
                quad(out, m, x, 0, end, 120, 7, x, 0, end, 120, tint(WHITE, a * opacity));
            }
        }
        float shift = 23 * (1 - s.entry) + 11 * s.exit;
        float bob = 1.6f * sin(.12f * s.age);
        quad(out, m, 6 + shift, bob, 134 + shift, 120 + bob, 10,
                718, 240, 590, 360, tint(WHITE, a));
        quad(out, m, 590 - shift, -bob, 718 - shift, 120 - bob, 11,
                590, 240, 718, 360, tint(WHITE, a));
        // Inward-facing embossed profiles under the two articulated skulls.
        quad(out, m, -3 + shift, bob - 2, 133 + shift, 118 + bob, 11,
                136, 240, 0, 360, tint(WHITE, a));
        quad(out, m, 591 - shift, -bob - 2, 727 - shift, 118 - bob, 11,
                0, 240, 136, 360, tint(WHITE, a));
        quad(out, m, 350, 46, 378, 84, 15, 350, 286, 378, 324, tint(WHITE, a));
        // Recessed type beds sit over the runic lettering, leaving its contours visible.
        quad(out, m, 184, 15, 540, 53, 12, 386, 244, 582, 292, tint(WHITE, .94f * a));
        quad(out, m, 245, 79, 479, 108, 12, 386, 296, 582, 320, tint(WHITE, .98f * a));
        for (int side = -1; side <= 1; side += 2) {
            float x = CENTRE + side * 145;
            quad(out, m, x - 6, 26, x + 6, 42, 14, 872, 0, 904, 32, tint(purple, a * s.light));
        }
        if (s.danger > .01f) {
            int cracks = tint(mix(0xec81ff, 0xff3d77, s.danger),
                    s.danger * a * (.74f + .18f * sin(s.age * .34f)));
            quad(out, m, 0, 0, 718, 55, 10, 0, 120, 718, 175, cracks);
            quad(out, m, 0, 78, 718, 120, 10, 0, 198, 718, 240, cracks);
        }
        float charge = Math.max(s.resonance, s.damage);
        if (charge > .1f || s.danger > .3f) {
            int index = (int)(s.age / 4);
            float v = 332 + 48 * (index % 3), v2 = 332 + 48 * ((index + 1) % 3);
            float fade = smooth(s.age / 4 - index);
            float spark = a * (charge + .35f * s.danger) * .73f;
            for (int side = -1; side <= 1; side += 2) {
                float x = CENTRE + side * 153;
                quad(out, m, x - 111, 41, x + 111, 65, 19, 736, v, 986, v + 40, tint(0xffbdff, spark * (1 - fade)));
                quad(out, m, x - 111, 41, x + 111, 65, 19, 736, v2, 986, v2 + 40, tint(0xffbdff, spark * fade));
            }
        }
    }

    private static void meter(VertexConsumer out, Matrix4f m, DragonHudState s, float a, int purple) {
        float left = LEFT + 256 * (1 - s.entry);
        float right = RIGHT - 256 * (1 - s.entry);
        float end = Math.min(right, LEFT + (RIGHT - LEFT) * s.fill);
        float trail = Math.min(right, LEFT + (RIGHT - LEFT) * s.trail);
        // Clip both geometry and UVs. The source highlights never stretch as health changes.
        strip(out, m, left, right, 13, 120, tint(0x45245b, a));
        strip(out, m, Math.max(left, end), trail, 14, 360, tint(0xffb5ec, .87f * a));
        strip(out, m, left, end, 15, 120, tint(WHITE, a));
        strip(out, m, left, end, 16, 360, tint(mix(0xf295ff, 0xff183f, s.danger),
                a * (.09f + .23f * s.light + .58f * s.danger)));
        if (end > left) {
            for (int dir = -1; dir <= 1; dir += 2) {
                float span = 216;
                float phase = (s.age * (dir < 0 ? 5.8f : 7.3f)) % (512 + span);
                float x = dir < 0 ? RIGHT - phase : LEFT - span + phase;
                float x0 = Math.max(x, left), x1 = Math.min(x + span, end);
                if (x1 <= x0) continue;
                float u0 = 736 + (x0 - x) * 256 / span, u1 = 736 + (x1 - x) * 256 / span;
                quad(out, m, x0, 58, x1, 75, 17, u0, 176, u1, 216, tint(0xffedff, a * (.32f + .5f * s.light)));
                quad(out, m, x0, 55, x1, 76, 18, u0, 224, u1, 248, tint(0xffcbff, a * .37f));
            }
            glow(out, m, end, 66, 19, 24, 26, purple, .68f * a);
            quad(out, m, end - 4, 57, end + 4, 75, 20, 872, 0, 904, 32, tint(0xffddff, .92f * a));
        }
        if (s.resonance > 0) {
            // Use only the active synced attack. No timed predictions of combat events.
            if (s.attackType == 1 || s.attackType == 3) {
                float wave = s.attackType == 1 ? smooth(s.pulse / 7) : 1 - smooth(s.pulse / 13);
                for (int side = -1; side <= 1; side += 2) {
                    float x = CENTRE + side * wave * 245;
                    glow(out, m, x, 65, 24, 90, 34, purple, s.resonance * a);
                    glow(out, m, x, 65, 25, 27, 24, WHITE, s.resonance * a);
                }
            } else if (s.attackType == 4) {
                float r = 17 + 38 * smooth(s.pulse / 17);
                quad(out, m, CENTRE - r, 65 - r, CENTRE + r, 65 + r, 24,
                        964, 0, 1012, 48, tint(0xffcdff, s.resonance * a * .7f));
            }
        }
        if (s.damage > .01f) {
            float impact = LEFT + (RIGHT - LEFT) * s.breakAt;
            glow(out, m, impact, 65, 20, 79, 51, 0xff9dff, s.damage * a);
            for (int i = 0; i < 9; i++) {
                float angle = i * 2.4f;
                float r = (1 - s.damage) * (23 + i * 2);
                float x = impact + r * sin(angle), y = 65 + .69f * r * sin(angle + 1.57f);
                quad(out, m, x - 3, y - 5, x + 3, y + 5, 23, 872, 0, 904, 32,
                        tint(i % 2 == 0 ? WHITE : purple, s.damage * a));
            }
        }
    }

    private static void strip(VertexConsumer out, Matrix4f m, float l, float r, int z, int row, int color) {
        if (r > l) quad(out, m, l, 55, r, 78, z, l, row + 55, r, row + 78, color);
    }

    private static void motes(VertexConsumer out, Matrix4f m, DragonHudState s, float a, int purple) {
        // Fixed pool of deterministic sprite paths; no world particles or random per-frame spawning.
        for (int i = 0; i < 24; i++) {
            float p = (i * .618034f + s.age * (.014f + (i % 4) * .003f)) % 1;
            float life = sin(p * TAU / 2);
            boolean soul = i % 7 == 0;
            float x = 86 + (i * 137 % 554) + 8 * sin(i + p * 5);
            x += (x - CENTRE) * (s.exit - (1 - s.entry)) * .14f;
            float y = 87 - 69 * p + 10 * sin(i * 13) - 17 * s.exit;
            float size = (soul ? 9 : 4.2f + i % 4) * (.75f + .4f * s.light + s.exit);
            float alpha = a * life * (soul ? .64f : .97f);
            if (soul) {
                quad(out, m, x - size, y - size, x + size, y + size * 1.7f, 21,
                        875, 54, 923, 120, tint(purple, alpha));
            } else {
                quad(out, m, x - size, y - size, x + size, y + size, 22,
                        912, 0, 960, 48, tint(i % 3 == 0 ? WHITE : purple, alpha));
            }
        }
    }

    /** A spinning hexagonal double pyramid with a bevelled girdle. Real projected XYZ faces. */
    private static void crystal(VertexConsumer out, Matrix4f m, DragonHudState s, float a, int purple) {
        float t = s.age * .037f + (1 - s.entry) * 1.7f + s.exit * 1.8f;
        float y = 65 + 1.4f * sin(s.age * .12f);
        float radius = 13.5f + s.resonance * 2.3f + 1.5f * s.damage;
        float h = 18 + s.light * 2;
        glow(out, m, CENTRE, y, 26, 108, 82, purple, a * (.55f + .45f * s.light));
        for (int i = 0; i < 6; i++) {
            float angle = t + i * TAU / 6;
            float x0 = radius * sin(angle), x1 = radius * sin(angle + TAU / 6);
            if (x1 <= x0) continue;
            float z0 = radius * sin(angle + TAU / 4), z1 = radius * sin(angle + TAU / 6 + TAU / 4);
            float shine = clamp(.5f + .5f * sin(angle + 2.22f));
            float specular = shine * shine * shine;
            int top = tint(mix(purple, 0xfff9ff, .14f + .82f * specular), a);
            int belt = tint(mix(0x40145e, purple, .27f + .7f * shine), a);
            int bottom = tint(mix(0x1e062c, purple, .14f + .73f * specular), a);
            float l = CENTRE + x0, r = CENTRE + x1;
            vertex(out, m, CENTRE,y-h,47,844,257,top);
            vertex(out, m, l,y-3,47+z0,813,319,top);
            vertex(out, m, r,y-3,47+z1,875,319,top);
            vertex(out, m, CENTRE,y-h,47,844,257,top);
            vertex(out, m, l,y-3,47+z0,813,257,belt);
            vertex(out, m, l,y+3,47+z0,813,319,belt);
            vertex(out, m, r,y+3,47+z1,875,319,belt);
            vertex(out, m, r,y-3,47+z1,875,257,belt);
            vertex(out, m, l,y+3,47+z0,813,257,bottom);
            vertex(out, m, CENTRE,y+h,47,844,319,bottom);
            vertex(out, m, CENTRE,y+h,47,844,319,bottom);
            vertex(out, m, r,y+3,47+z1,875,257,bottom);
        }
        float flare = s.light * .40f + .66f * s.damage;
        glow(out, m, CENTRE, y, 66, 46, 57, purple, a * flare);
        quad(out, m, 347, y - 17, 377, y + 17, 67, 912, 0, 960, 48, tint(WHITE, a * (.7f + flare)));
    }

    private static void labels(GuiGraphics g, Component name, DragonHudState s, float alpha) {
        Font font = Minecraft.getInstance().font;
        String title = name.getString();
        if (font.width(title) > 220) title = font.plainSubstrByWidth(title, 208) + "...";
        label(g, font, title, 21, Math.min(2.9f, 265f / Math.max(1, font.width(title))), tint(0xffeaff, alpha));
        if (!s.maneuver.isBlank() && !s.dying()) {
            String caption=font.plainSubstrByWidth(s.maneuver,164);
            label(g,font,caption,41,Math.min(1.4f,210f/Math.max(1,font.width(caption))),tint(0xe3b9ff,alpha));
        }
        label(g, font, s.numbers, 85, Math.min(2.42f, 191f / Math.max(1, font.width(s.numbers))),
                tint(mix(0xe4caff, 0xff94af, s.danger), alpha));
    }

    private static void label(GuiGraphics g, Font font, String text, int y, float size, int color) {
        PoseStack p = g.pose();
        p.pushPose();
        try {
            p.translate(CENTRE, y + (y == 21 ? 2.9f - size : 2.42f - size) * 3.5f, 79);
            p.scale(size, size, 1);
            g.drawString(font, text, -font.width(text) * .5f, 0, color, true);
        } finally {
            p.popPose();
        }
    }

    static int tint(int rgb, float alpha) {
        return (rgb & WHITE) | Math.round(clamp(alpha) * 255) << 24;
    }

    static int mix(int a, int b, float t) {
        int k = (int)(clamp(t) * 256);
        int rb = ((a & 0xff00ff) * (256 - k) + (b & 0xff00ff) * k) >>> 8 & 0xff00ff;
        return rb | (((a & 0xff00) * (256 - k) + (b & 0xff00) * k) >>> 8 & 0xff00);
    }

    static void eye(VertexConsumer out, Matrix4f m, float x, float y, float z, DragonHudState s, float alpha) {
        int color = mix(0xce3cff, 0xff244e, s.danger);
        glow(out, m, x, y, z, 49, 30, color, alpha * (.53f + .4f * s.light));
        quad(out, m, x - 10, y - 5, x + 10, y + 5, z + 1, 386, 331, 446, 352, tint(color, alpha));
        quad(out, m, x - 6, y - 3, x + 6, y + 3, z + 2, 386, 331, 446, 352, tint(WHITE, alpha));
    }

    private static void glow(VertexConsumer out, Matrix4f m, float x, float y, float z,
                             float w, float h, int color, float alpha) {
        quad(out, m, x - w/2, y - h/2, x + w/2, y + h/2, z, 736, 0, 864, 128, tint(color, alpha));
    }

    private static void quad(VertexConsumer out, Matrix4f m, float l, float t, float r, float b,
                             float z, float u0, float v0, float u1, float v1, int color) {
        if ((color >>> 24) < 2) return;
        vertex(out, m, l, t, z, u0, v0, color);
        vertex(out, m, l, b, z, u0, v1, color);
        vertex(out, m, r, b, z, u1, v1, color);
        vertex(out, m, r, t, z, u1, v0, color);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, float x, float y, float z, float u, float v, int c) {
        out.addVertex(m, x, y, z).setColor(c).setUv(u / 1024, v / 512).setLight(LightTexture.FULL_BRIGHT);
    }
}
