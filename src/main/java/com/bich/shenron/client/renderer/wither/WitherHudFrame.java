package com.bich.shenron.client.renderer.wither;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import static com.bich.shenron.client.renderer.wither.WitherHudState.*;

/** Coordinates are in a 718 x 120 lens, x=0 on the sternum. Each rail has a bevel, a
 * recessed well and a raised fluid surface. The unlit material contains no baked HUD. */
final class WitherHudFrame {
    static final RenderType MATERIAL = RenderType.text(ResourceLocation.parse("shenronvoid:textures/gui/guardian_wither/apocalypse.png"));
    private static final int BONE = 0xd8d1c9, SHADE = 0x383042, STEEL = 0x82798e;
    private static final float INNER = 28, OUTER = 301, SPAN = OUTER - INNER;
    private VertexConsumer out;
    private Matrix4f matrix;
    private float alpha;
    private int hue;

    static int tint(int rgb, float a) { return (rgb & 0xffffff) | (Math.round(255 * clamp(a)) << 24); }

    static int mix(int a, int b, float u) {
        int n = Math.round(clamp(u) * 256), inverse = 256 - n;
        return ((((a & 0xff00ff) * inverse + (b & 0xff00ff) * n) >>> 8) & 0xff00ff)
                | ((((a & 0xff00) * inverse + (b & 0xff00) * n) >>> 8) & 0xff00);
    }

    void start(VertexConsumer consumer, Matrix4f m, float a, int color) {
        out = consumer;
        matrix = m;
        alpha = a;
        hue = color;
    }

    void release() { out = null; matrix = null; }

    private void v(float x, float y, float z, float u, float t, int color) {
        out.addVertex(matrix, x, y, z).setColor(color).setUv(u / 512, t / 256).setLight(LightTexture.FULL_BRIGHT);
    }

    private void strip(float x, float end, float y, float bottom, float z, float z2,
                       float u, float t, float us, float ts, int topColor, int bottomColor) {
        v(x, y, z, u, t, topColor);
        v(x, bottom, z2, u, t + ts, bottomColor);
        v(end, bottom, z2, u + us, t + ts, bottomColor);
        v(end, y, z, u + us, t, topColor);
    }

    void glow(float x, float y, float z, float w, float h, int color, float brightness, boolean star) {
        int c = tint(color, brightness * alpha);
        strip(x - w/2, x + w/2, y - h/2, y + h/2, z, z, star ? 128 : 0, 128, 128, 128, c, c);
    }

    // A tapered segment with a lit crest, broad lower plane and dark return edge.
    private void ridge(float x, float y, float w, float end, float ey, float ew, float z, int light, int dark) {
        if (x > end) { ridge(end, ey, ew, x, y, w, z, light, dark); return; }
        int hi = tint(light, alpha), lo = tint(dark, alpha), mid = tint(mix(dark, light, .38f), alpha);
        float len = Math.min(480, end - x);
        v(x, y-w, z, 0, 64, hi); v(x, y, z+w*.7f, 0, 76, mid);
        v(end, ey, z+ew*.7f, len, 76, mid); v(end, ey-ew, z, len, 64, hi);
        v(x, y, z+w*.7f, 0, 74, mid); v(x, y+w, z, 0, 95, lo);
        v(end, ey+ew, z, len, 95, lo); v(end, ey, z+ew*.7f, len, 74, mid);
    }

    void rails(WitherHudState s) {
        float bloom = .36f + s.power*.18f + s.surge*.3f + s.damage*.26f;
        glow(0, 65, 1, 710, 109, 0x160b22, .85f, false);
        glow(0, 46, 2, 358, 99, hue, bloom, false);
        float tilt = .16f * (1-s.entry) + .024f * sin(s.constant*.082f) + .07f * s.damage;
        for (int d = -1; d <= 1; d += 2) {
            float x0 = d < 0 ? -OUTER : INNER;
            float x1 = x0 + SPAN;
            glow(d*171, 72, 6, 371, 68, hue, bloom, false);
            // Obsidian socket and the upper/lower lips sit at different depths.
            ridge(x0, 71, 18, x1, 71, 18, 11, 0x564962, 0x090612);
            ridge(x0, 60, 5, x1, 60, 5, 28, STEEL, 0x161125);
            ridge(x0, 83, 5, x1, 83, 5, 28, 0xa093ad, 0x120e21);
            int rim = tint(mix(STEEL, hue, .38f), alpha);
            int dark = tint(0x10091b, alpha);
            strip(x0,x1,60,63,36,23,0,64,272,24,rim,dark);
            strip(x0,x1,62,81,23,23,0,96,270,31,dark,tint(0x382343,alpha));
            strip(x0,x1,80,83,23,36,0,65,272,24,dark,rim);
            float offset = d < 0 ? 0 : 1;
            float pct = clamp(s.fill*2 - offset), delayed = clamp(s.trail*2 - offset);
            if (delayed > pct) {
                int hot = tint(0xffe8fb, alpha);
                strip(x0+SPAN*pct, x0+SPAN*delayed,62,81,25,25,0,0,200,31,hot,tint(0xff658a, alpha));
            }
            if (pct > 0) {
                float end = x0 + SPAN * pct;
                float flow = (s.constant*1.36f) % 256;
                int lit = tint(mix(hue, 0xffffff, .47f+s.damage*.5f), alpha);
                int deep = tint(mix(0x110824, hue, .78f + .17f*s.power), alpha);
                int edge = tint(mix(hue, 0xffffff, .34f), alpha);
                strip(x0,end,62,66,28,34,flow,1,235*pct,6,lit,edge);
                strip(x0,end,66,78,34,34,flow,7,235*pct,19,edge,deep);
                strip(x0,end,78,81,34,28,flow,26,235*pct,5,deep,edge);
                int vein = tint(0xf0ebff, alpha*(.78f+.22f*s.surge));
                strip(x0,end,62,81,35,35,256-(s.constant*2.14f)%256,32,222*pct,31,vein,vein);
                if (pct < .999f) {
                    glow(end,71,38,28,43,hue,.94f,false);
                    glow(end,71,39,12,39,0xffffff,.92f,true);
                }
            }
            for (int i=1; i<5; i++) {
                float x = x0 + i*SPAN/5;
                ridge(x-4,57,2,x+4,57,2,38,BONE,SHADE);
                ridge(x-2,60,3,x+2,60,3,39,STEEL,SHADE);
                ridge(x-3,83,2,x+3,83,2,37,STEEL,SHADE);
            }
            float flare = 2*sin(.107f*s.constant+d) - tilt*21;
            float root = 302 - 24*(1-s.entry) - 8*s.cracks;
            // The terminal forks sweep around a floating, six-faced shard.
            for (int k=-1; k<=1; k+=2) {
                float baseY = 71+k*10;
                float tipY = baseY+k*(k<0 ? 31 : 22)+flare;
                ridge(d*(root-36),baseY,3,d*root,baseY+k*7,10,41,STEEL,0x0d0719);
                ridge(d*(root-13),baseY+k*4,7,d*(root+18),tipY-k*8,5,43,BONE,SHADE);
                ridge(d*(root+18),tipY-k*8,5,d*(root+29),tipY-k*1,0,43,BONE,SHADE);
                ridge(d*(root-31),baseY+k*2,3,d*(root-12),tipY+k*3,0,40,0xb9afc6,SHADE);
                ridge(d*(root+9),baseY,6,d*(root+44),baseY+k*10+flare,0,40,STEEL,0x090711);
                ridge(d*(root-38),baseY,3,d*(root-29),baseY+k*10,0,43,BONE,SHADE);
            }
            ridge(d*(root-13),71,16,d*(root+8),71,22,45,0xb6acc1,0x170d2c);
            ridge(d*(root+8),71,22,d*(root+34),71,0,45,STEEL,0x0c0813);
            glow(d*root,71,65,57,66,hue,.92f,false);
            shard(d*root,71+flare*.45f,68,10,15,s.constant*.057f*d);
            glow(d*root,70,82,27,38,0xfffaff,.71f,true);
        }
    }

    private void shard(float x, float y, float z, float r, float h, float angle) {
        for (int i=0; i<6; i++) {
            float t = angle + i*1.047198f;
            float l = x + r*sin(t), right = x + r*sin(t+1.047198f);
            if (right <= l) continue;
            float a = z+r*sin(t+1.570796f), b = z+r*sin(t+2.617994f);
            int c = tint(mix(hue,0xffffff,.5f+.49f*sin(t+2.5f)),alpha);
            int low = tint(mix(0x1b0b38,hue,.53f+.38f*sin(t+2.05f)),alpha);
            v(x,y-h,z,24,96,c); v(l,y,a,0,112,c); v(right,y,b,48,112,c); v(x,y-h,z,24,96,c);
            v(l,y,a,0,97,low); v(x,y+h,z,24,126,low); v(x,y+h,z,24,126,low); v(right,y,b,48,97,low);
        }
    }

    void plate(float x, float y, float w, float h, float z) {
        int edge = tint(mix(0x42384e,hue,.27f),alpha);
        int mid = tint(0x130f1d,alpha);
        strip(x-w,x+w,y-h,y+h,z,z,0,96,2*w,30,mid,tint(0x271a37,alpha));
        strip(x-w,x+w,y-h-2,y-h,z+1,z+1,0,64,2*w,7,edge,mid);
        for (int d=-1; d<=1; d+=2) {
            ridge(x+d*w,y,h+1,x+d*(w+19),y,0,z,0x564463,0x0c0715);
            ridge(x+d*(w-10),y-h,1,x+d*(w+7),y-h,2,z+2,BONE,SHADE);
            glow(x+d*(w+6),y,z+12,19,17,hue,.94f,true);
        }
    }

    void ash(WitherHudState s) {
        for (int i=0; i<s.seed.length; i++) {
            float r=s.seed[i];
            boolean scatter = i>=24;
            if (scatter && s.cracks==0 && !s.spawning && s.surge<.2f) continue;
            float t = s.constant*(.011f+.018f*r) + r*13;
            t -= (int)t;
            float life = sin(t*3.141593f);
            float dir = (i&1)==0 ? 1 : -1;
            float x = dir*(238+r*86+sin(7*t+i)*10);
            float y = 88-t*68+13*sin(i*3.3f);
            if (scatter) {
                float u = s.spawning ? 1-t : t;
                x = dir*(i%3*19+u*(29+r*102));
                y = 61-u*(11+r*45)+sin(i*1.4f)*15;
                life *= s.spawning ? 1 : Math.max(s.cracks,s.surge);
            }
            int c = i%3==0 ? 0xfff3d7 : hue;
            float size = (1.4f + r*3.1f)*life*(1+s.cracks);
            float z = 88+sin(i+6*t)*49;
            if (scatter && s.cracks>0) z+=84;
            ridge(x-size*.62f,y,size*.4f,x+size*.62f,y+size*sin(i+t*5),size*.32f,z,c,SHADE);
            if (i%3==0) glow(x,y,z+5,size*4,size*4,c,life*.8f,false);
        }
    }
}
