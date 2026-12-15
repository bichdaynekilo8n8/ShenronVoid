package com.bich.shenron.hud.client;

import static com.bich.shenron.hud.client.HudSprites.*;
import static com.bich.shenron.hud.client.HudTiming.*;

/** Fixed per-bar slots. Positions are evaluated from birth time, even on slow frames. */
public final class LindverHudParticles {
    private static final int CAP = 36;
    private final float[] born = new float[CAP], start = new float[CAP], speed = new float[CAP];
    private final boolean[] inward = new boolean[CAP];
    private int bursts, repairs, cursor;
    public LindverHudParticles() { reset(); }
    public void reset() {
        java.util.Arrays.fill(born,-5);
        bursts = repairs = cursor = 0;
    }
    private void burst(LindverHudMotion m, int seed, int count, boolean glass, boolean repair) {
        for (int i=0; i<count; i++) {
            int slot = cursor++ % CAP, code = mix(seed+cursor*231);
            born[slot] = m.age;
            inward[slot] = repair;
            float f = (code & 1023)/1024f;
            start[slot] = glass ? (i%2==0 ? 31 : 104)+f*49 : 22+140*f;
            speed[slot] = 7+(code>>>11 & 15);
        }
    }
    public void render(HudBatch h, LindverHudMotion m, int seed, boolean glass, int tint) {
        if (m.bursts != bursts) { bursts = m.bursts; burst(m, seed, h.particleLimit, glass, false); }
        if (m.repairs != repairs) { repairs = m.repairs; burst(m, seed, h.particleLimit/2, glass, true); }
        float y = glass ? 25.5f : 19.5f;
        for (int i=0; i<CAP; i++) {
            float f = (m.age-born[i])/(inward[i] ? .53f : .91f);
            if (f<0 || f>=1) continue;
            float t = inward[i] ? 1-f : f;
            float x = start[i]+((i&2)==0 ? -1 : 1)*speed[i]*t*.55f;
            float py = y-speed[i]*t+26*t*t;
            float size = 2.5f+(i%3)*.7f;
            h.center(i%6==0 ? RUNE[i%4] : inward[i] ? SPARK : SHARD, x, py, size, size,
                    tint, (1-t*t)*(inward[i] ? smooth(0,.18f,f) : 1));
            h.center(GLOW,x,py,8,6,tint,.38f*(1-t));
        }
    }
}
