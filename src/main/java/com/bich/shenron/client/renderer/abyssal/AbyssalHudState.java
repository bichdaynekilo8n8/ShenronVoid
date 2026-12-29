package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip;
import net.minecraft.network.chat.Component;
import com.bich.shenron.world.fracture.AbyssalCues;
import com.bich.shenron.world.fracture.GuardianAppearance;

import static com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip.*;

final class AbyssalHudState {
    static final int PARTICLES = 48;
    static final Component[] LABELS = {
            Component.empty(), Component.translatable("hud.shenronvoid.abyssal.phase_1"),
            Component.translatable("hud.shenronvoid.abyssal.phase_2"),
            Component.translatable("hud.shenronvoid.abyssal.phase_3")
    };
    final float[] seed = new float[PARTICLES];
    private int entry, sampledAt, hitAt, changedAt, switchedAt;
    private float hp, max, fill, delayed, previousFill, previousDelayed;
    private boolean ready;

    int phase, fromPhase, cue, deathTicks;
    float phaseMix;
    Clip attack = IDLE, clip = IDLE, previousClip = IDLE;
    float age, time, t, death, ratio, trail, hit, change, flow, beam, angle, slope;
    float clipTime, previousTime, blend, beat, charge, impact, dim, lift, fracture, fade, lastBeat;
    boolean reduced;
    Component health, skill;
    int direction;
    float castAge;

    AbyssalHudState(int salt) {
        for (int i = 0; i < seed.length; i++) {
            salt = salt * 1664525 + 1013904223;
            seed[i] = (salt >>> 8) * 0x1.0p-24f;
        }
    }

    void vital(int now, float hpNow, float maxNow, int authoritativePhase, boolean percent) {
        if (ready && now == sampledAt) return;
        hpNow = Math.clamp(hpNow, 0, maxNow);
        float target = hpNow / maxNow;
        if (!ready || max != maxNow || now - sampledAt > 20) {
            entry = ready ? Math.min(entry, now - 10) : now;
            hitAt = changedAt = now - 100;
            fill = delayed = target;
            fromPhase = authoritativePhase;
        } else {
            if (hpNow < hp) hitAt = now;
            if (authoritativePhase != phase) {
                changedAt = now;
                fromPhase = phase;
            }
        }
        if (!ready || hpNow != hp || maxNow != max) {
            health = Component.literal(percent ? Math.round(target * 100) + "%" : amount(hpNow) + " / " + amount(maxNow));
        }
        hp = hpNow;
        max = maxNow;
        previousFill = fill;
        previousDelayed = delayed;
        fill = approach(fill, target, .48f);
        if (target >= delayed) delayed = target;
        else if (now - hitAt > 6) delayed = approach(delayed, target, .145f);
        delayed = Math.max(fill, delayed);
        phase = Math.clamp(authoritativePhase, 1, 3);
        sampledAt = now;
        ready = true;
    }

    void frame(float partial, Clip next, float actionAge, int outcome, float beamLength, float relativeYaw,
               float beamPitch, float beatAge, boolean reducedFlash) {
        float p = unit(partial);
        age = Math.max(0, sampledAt - entry + p);
        time = age;
        // Both copies of the strip have the same pattern, so wrapping keeps the same texture phase.
        flow = (age * 2.5f) % 256;
        phaseMix = smooth((sampledAt - changedAt + p) / 16);
        t = Math.max(0, actionAge);
        if (clip != next) {
            previousClip = clip;
            previousTime = clipTime;
            clip = next;
            switchedAt = sampledAt;
        }
        float inClip = sampledAt - switchedAt + p;
        clipTime = next.duration == 0 ? inClip : Math.min(t, next.duration);
        blend = smooth(inClip / 4);
        attack = next.duration == 0 || next == DEATH ? IDLE : next;
        cue = outcome;
        death = next == DEATH ? t : 0;
        deathTicks = (int)death;
        ratio = lerp(previousFill, fill, p);
        trail = Math.max(ratio, lerp(previousDelayed, delayed, p));
        reduced = reducedFlash;
        float strength = reduced ? .20f : 1;
        hit = strength * (1 - smooth((sampledAt - hitAt + p) / 9));
        change = strength * (1 - smooth((sampledAt - changedAt + p) / 26));
        beam = attack == BEAM ? beamLength : 0;
        angle = relativeYaw;
        slope = beamPitch;
        beat = beatAge < 0 ? 0 : strength * (pulse(beatAge, 0, 7) + .52f*pulse(beatAge, 7, 7));
        charge = switch (attack) {
            case SONIC -> smooth(t / 32) * (1 - smooth((t - 32) / 5));
            case BEAM -> t < 30 ? smooth(t / 30) : beam > 0 ? 1 : 0;
            case ROAR, PHASE, ECHO -> smooth(t / 18) * (1 - smooth((t - 20) / 10));
            case HARVEST -> smooth(t / 10) * (1 - smooth((t - 40) / 40));
            default -> 0;
        } * strength;
        impact = switch (attack) {
            case AWAKEN, EMERGE -> pulse(t, 62, 16);
            case ROAR -> pulse(t, 18, 12);
            case SWIPE -> pulse(t, 12, 8) + pulse(t, 26, 8);
            case SLAM -> pulse(t, 24, 16);
            case SONIC -> cue > 0 ? pulse(t, 32, 12) : 0;
            case ECHO -> pulse(t, 20, 16) + (cue > 0 ? pulse(t, 44, 6) : 0);
            case SPIKES -> cue > 0 ? pulse(t, cue == 2 ? 28 : 20, 12) : 0;
            case SEIZE -> cue == 2 ? pulse(t, 40, 12) : cue == 1 ? pulse(t, 10, 7) : 0;
            case ERUPT -> .6f * pulse(t, 10, 8) + pulse(t, 18, 12);
            case BEAM -> beam > 0 ? pulse(t, 30, 10) : 0;
            case PHASE -> pulse(t, 20, 20);
            case LEAP -> pulse(t, 10, 8);
            case LAND -> pulse(t, 0, 16);
            case TOTEMS -> cue > 0 ? pulse(t, 16, 12) : 0;
            case HARVEST -> cue > 0 ? pulse(t, 10, 9) : 0;
            case GRASP -> ((cue & 1) != 0 ? pulse(t, 12, 8) : 0) + ((cue & 2) != 0 ? pulse(t, 34, 12) : 0);
            default -> 0;
        } * strength;
        float jump = unit((t - 10) / 18);
        lift = attack == LEAP ? 4 * jump * (1 - jump) : 0;
        dim = switch (attack) {
            case BURROW -> 1 - .67f * smooth(t / 25);
            case ERUPT -> .33f + .67f * smooth(t / 10);
            case STAGGER -> .48f + .45f * smooth((t - 56) / 14);
            default -> 1;
        };
        lastBeat = strength * smooth((death - 78) / 16) * (1 - smooth((death - 96) / 4));
        fade = smooth(age / 10) * (1 - smooth((death - 86) / 14));
        fracture = strength * Math.max(Math.max(hit, impact * .7f), Math.max(phase == 3 ? .72f : 0, smooth(death / 70)));
    }

    void combat(GuardianAppearance.Combat cast, double now) {
        String name = AbyssalCues.label(cast.attack());
        if (name == null) {
            skill = null;
            direction = 0;
            return;
        }
        if (skill == null || !(skill.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents contents)
                || !contents.getKey().equals(name)) skill = Component.translatable(name);
        int state = cast.abyssalState();
        int tune = cast.phase();
        castAge = (float)Math.max(0,now-cast.tick());
        float strength = reduced ? .27f : 1;
        charge = strength*(float)AbyssalCues.charge(state,tune,castAge,cue);
        impact = strength*(float)AbyssalCues.recoil(state,tune,castAge,cue);
        direction = attack == BEAM ? cue == 1 ? 1 : cue == 2 ? -1 : 0 : 0;
        if (attack == HEART && castAge >= 120) dim = .56f + .44f*smooth((castAge-120)/45);
    }

    private static String amount(float value) {
        if (value > 0 && value < .1f) return "<0.1";
        float rounded = Math.round(value * 10) / 10f;
        return rounded == (int)rounded ? Integer.toString((int)rounded) : Float.toString(rounded);
    }

    private static float approach(float a, float b, float f) {
        return Math.abs(a-b) < .0001f ? b : lerp(a,b,f);
    }

    static float unit(float v) { return Math.clamp(v, 0, 1); }
    static float smooth(float v) { v = unit(v); return v*v*(3-2*v); }
    static float pulse(float v, float at, float n) { return v < at ? 0 : 1 - smooth((v-at)/n); }
    static float lerp(float a, float b, float f) { return a + (b-a)*f; }
    static float sin(float x) { return (float)Math.sin(x); }
    static float cos(float x) { return (float)Math.cos(x); }
}
