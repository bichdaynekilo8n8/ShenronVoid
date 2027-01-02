package com.bich.shenron.reborn.client;

import net.minecraft.network.chat.Component;

/** Visual history for one tracked UUID. Time is measured in fractional client ticks. */
final class DragonHudState {
    static final float DEATH_TICKS = 17;
    private double start, last, hit = -100, special = -100, death = Double.NaN;
    private float initialDuration, hp, max, lastRatio;
    int attackType;
    float pulse;
    private boolean glow, reduced;
    private int phase;
    private double switched = -100;
    boolean started;
    Component numbers, maneuver;
    float age, entry, exit, fill, trail, damage, breakAt, danger, attack, resonance, light, breath, phaseLight;

    void sample(double now, float health, float maximum, boolean spawning, int phase,
                int type, float elapsed, boolean glowing, boolean reduced) {
        maximum = Math.max(0.0001f, maximum);
        health = Math.min(maximum, Math.max(0, health));
        this.reduced = reduced;
        float ratio = clamp(health / maximum);
        if (!started) {
            started = true;
            start = last = now;
            initialDuration = spawning ? 15 : 8;
            fill = trail = lastRatio = ratio;
        }
        now = Math.max(last, now);
        if (phase > 0 && this.phase > 0 && this.phase != phase) switched = now;
        phaseLight = com.bich.shenron.hud.client.BossHudStyle.phaseGlow(now - switched);
        float dt = (float)(now - last);
        if (phase != 0 && this.phase != 0 && health < hp && ratio < lastRatio) {
            hit = now;
            breakAt = ratio;
            trail = Math.max(trail, fill);
        }
        if (hp != health || max != maximum || this.phase != phase) {
            this.phase = phase;
            hp = health;
            max = maximum;
            numbers = Component.literal(phase == 0 ? Math.round(100 * ratio) + "%"
                    : number(health) + " / " + number(maximum) + switch (phase) {
                        case 2 -> " · II";
                        case 3 -> " · III";
                        default -> " · I";
                    });
        }
        if (health == 0 && !dying()) death = now;
        if (health > 0) death = Double.NaN;
        if ((type != attackType && type > 0) || (glowing && !glow)) special = now;
        attackType = type;
        glow = glowing;
        lastRatio = ratio;
        float pending = (float)Math.max(0, now - Math.max(last, hit + 5));
        last = now;
        age = (float)(now - start);
        entry = smooth(age / initialDuration);
        exit = dying() ? clamp((float)(now - death) / DEATH_TICKS) : 0;
        damage = (1 - smooth((float)(now - hit) / 6)) * (reduced ? .25f : 1);
        fill = approach(fill, ratio, dt, dying() ? 1.3f : 2.3f);
        trail = ratio >= trail ? fill : Math.max(fill, approach(trail, ratio, pending, 5.2f));
        danger = approach(danger, Math.max(phase == 3 ? .55f : 0, smooth((.32f - ratio) / .25f)), dt, 2.4f);
        attack = approach(attack, !dying() && type != 0 ? 1 : 0, dt, 2);
        pulse = elapsed >= 0 ? elapsed : (float)(now - special);
        resonance = switch (type) {
            case 1 -> burst(pulse, 7);                       // impact
            case 2 -> .48f * burst(pulse, 8);                // sweep
            case 3 -> .85f * burst(pulse, 13);               // breath
            case 4 -> burst(pulse, 17);                      // crystal laser
            case 5 -> .29f;
            default -> 0;
        };
        if (reduced) resonance *= .3f;
        breath = .5f + .5f * sin(age * .094f);
        light = clamp(.22f + .19f * breath + .19f * attack + .35f * resonance
                + .18f * danger + (glowing ? .16f : 0) + damage * .55f);
    }

    void fade(double now) {
        sample(now, 0, max, false, phase, 0, -1, false, reduced);
    }

    boolean dying() { return !Double.isNaN(death); }

    static int attack(String action) {
        return switch (action) {
            case "wing_buffet", "fracas", "attack_fireball", "roar" -> 1;
            case "rapt", "attack_charge", "tail_sweep" -> 2;
            case "breath", "wing_gale", "plasma_barrage" -> 3;
            case "crystal_laser", "abyssal_sweep", "crystal_resonance", "eternity_cross", "fall_of_eternity" -> 4;
            case "void_strafing_run", "void_cyclone" -> 3;
            case "eclipse_dive", "predators_feint" -> 2;
            case "eternity_exhausted" -> 5;
            default -> 0;
        };
    }

    private static float burst(float t, float duration) {
        return smooth(t / 1.6f) * (1 - smooth(t / duration));
    }

    private static float approach(float a, float b, float delta, float tau) {
        return Math.abs(a - b) < .0001f ? b : b + (a - b) * (float)Math.exp(-delta / tau);
    }

    private static String number(float value) {
        float rounded = Math.round(value * 10) / 10f;
        if (value > 0 && rounded == 0) return "<0.1";
        return rounded == (int)rounded ? Integer.toString((int)rounded) : Float.toString(rounded);
    }

    static float sin(float t) { return (float)Math.sin(t); }
    static float clamp(float x) { return Math.min(1, Math.max(0, x)); }
    static float smooth(float t) { t = clamp(t); return t * t * (3 - 2 * t); }
}
