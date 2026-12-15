package com.bich.shenron.client.event;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import com.bich.shenron.hud.client.HudBatch;
import com.bich.shenron.hud.client.LindverHudClientState.State;
import static com.bich.shenron.hud.client.HudSprites.*;
import static com.bich.shenron.hud.client.HudTiming.*;
import org.joml.Matrix4f;

/** Client-only Phase 3 effects; does not change either boss bar's gameplay values. */
final class ShenronPhase3HudEffects {
    private ShenronPhase3HudEffects() {
    }

    static void glint(GuiGraphics graphics, int hpLeft,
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

    static void arcs(HudBatch h, State s, int color, float power) {
        var m = s.motion;
        double time = m.age;
        for (int rail=0; rail<2; rail++) {
            double period = rail==0 ? 1.21 : 1.53;
            int slot = (int)(time/period);
            int bits = mix(s.seed + 547*slot + rail*317);
            float t = (float)(time-slot*period) - (bits&255)/510f;
            if (t<0 || t>=.52f || ((bits>>>8)&7)==0 && m.cast==0) continue;
            float f = t/.52f;
            float alpha = power * (float)Math.sin(Math.PI*f);
            float y = rail==0 ? 14.1f : 21.3f;
            int variant = (bits>>>12)&3;
            float width = 45+((bits>>>16)&31);
            float start = (bits>>>10 & 1)==0 ? 17 : 167-width;
            float x = start + (92-width/2-start)*smooth(0,1,f);
            int frame = variant*6 + Math.min(5,(int)(f*6));
            h.sprite(ARC[frame],x,y-3,width,6,color,alpha);
            h.center(GLOW,x+width/2,y,width+8,6,color,alpha*.32f);
        }
        if (m.cast>0) {
            h.center(GLOW,92,14,30,10,0xb7b6ff,m.cast);
            h.center(STAR,92,14,8+13*m.cast,7,0xffffff,m.cast);
        }
    }
}
