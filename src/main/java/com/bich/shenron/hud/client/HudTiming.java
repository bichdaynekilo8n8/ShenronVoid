package com.bich.shenron.hud.client;

import com.bich.shenron.combat.LindverUltimateLaserRules;

/** Pure, presentation-only clocks. No gameplay state is advanced here. */
public final class HudTiming {
    private HudTiming() {}
    public static float smooth(float start, float end, float value) {
        float x = LindverHudMotion.clamp((value-start)/(end-start));
        return x*x*(3-2*x);
    }
    public static float bell(float x) { return (float)Math.exp(-x*x); }
    public static float wave(double t) { return .5f + .5f*(float)Math.sin(t); }
    public static float cycle(double t) { return (float)(t-Math.floor(t)); }
    public static float period(float hp, boolean rage) {
        if (rage) return .55f;
        return .80f + .30f*smooth(.13f,.17f,hp) + .25f*smooth(.28f,.32f,hp)
                + .30f*smooth(.38f,.42f,hp) + .70f*smooth(.68f,.72f,hp);
    }
    public static int remaining(int ticks, int total) {
        return (total - Math.clamp(ticks, 0, total) + 19) / 20;
    }
    public static float laserPulse(int phase, float tick) {
        if (phase != 2 || !LindverUltimateLaserRules.firing((long)tick)) return 0;
        return 1-smooth(0, 7, (tick-LindverUltimateLaserRules.CHARGE_TICKS)%LindverUltimateLaserRules.PULSE_INTERVAL);
    }
    public static float lock(int order, float tick) {
        return smooth(172+4*order, 178+4*order, tick);
    }
    public static int blend(int a, int b, float f) {
        float k = LindverHudMotion.clamp(f);
        return mixByte(a>>16,b>>16,k)<<16 | mixByte(a>>8,b>>8,k)<<8 | mixByte(a,b,k);
    }
    private static int mixByte(int a, int b, float f) {
        return Math.round((1-f)*(a&255)+f*(b&255));
    }
    public static int mix(int x) {
        x ^= x >>> 16; x *= 0x7feb352d; x ^= x >>> 15; x *= 0x846ca68b;
        return x ^ (x >>> 16);
    }
}
