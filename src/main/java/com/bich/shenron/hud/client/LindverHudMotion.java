package com.bich.shenron.hud.client;

import static com.bich.shenron.hud.client.HudTiming.*;

/** Per-bar presentation. Gameplay transitions and first snapshots establish a fresh baseline. */
public final class LindverHudMotion {
    public float health, armor, trail, hitFlash, breakFlash, age, heal, recharge, impact, recoil;
    public float rage, critical, cast, beat, blink, wing, recovery, trailAlpha;
    public double cycles, flow;
    private float targetHealth, targetArmor, trailDelay, nextBlink, heartbeat, nextRecharge;
    private int blinkIndex;
    public int bursts, repairs;
    private int seed;

    public LindverHudMotion(float hp, float shield) { this(hp, shield, 0); }
    public LindverHudMotion(float hp, float shield, int seed) {
        health = trail = targetHealth = clamp(hp);
        armor = targetArmor = clamp(shield);
        this.seed = seed;
        heartbeat = period(health, false);
        cycles = (seed & 255)/256d;
        nextBlink = interval();
    }
    private float interval() { return 4 + (mix(seed + ++blinkIndex)&1023)/256f; }

    public void observe(float hp, float shield) {
        hp = clamp(hp); shield = clamp(shield);
        float loss = targetHealth-hp;
        if (loss > .000001f) {
            hitFlash = 1; trailDelay = .24f; trailAlpha = 1;
            trail = Math.max(trail, targetHealth);
            recoil = Math.max(recoil, smooth(.024f, .12f, loss));
        }
        if (loss < -.000001f) heal = 1;
        if (shield < targetArmor) {
            impact = 1;
            hitFlash = Math.max(hitFlash, .65f);
        }
        if (shield <= 0 && targetArmor > 0) { breakFlash = 1; bursts++; recharge = 0; }
        if (shield > targetArmor) {
            recharge = 1;
            if (targetArmor == 0 || age >= nextRecharge) { repairs++; nextRecharge = age+.38f; }
        }
        targetHealth = hp; targetArmor = shield;
        if (hp <= 0) health = 0;
        if (shield <= 0) armor = 0;
    }

    public void advance(float delta) { advance(delta, false, false, 0, 1); }
    public void advance(float delta, boolean enraged, boolean lastStand, float charge, int phase) {
        float dt = Float.isFinite(delta) ? Math.clamp(delta, 0f, .1f) : 0;
        if (dt == 0) return;
        age += dt;
        health = approach(health, targetHealth, dt, 16);
        armor = approach(armor, targetArmor, dt, 13);
        float decay = Math.max(0, dt-trailDelay);
        trailDelay = Math.max(0, trailDelay-dt);
        trail = Math.max(health, approach(trail, targetHealth, decay, 4));
        trailAlpha = Math.max(0, trailAlpha-decay*1.6f);
        hitFlash = Math.max(0, hitFlash-dt*3.5f);
        impact = Math.max(0, impact-dt*3);
        recoil = Math.max(0, recoil-dt*2);
        heal = Math.max(0, heal-dt*2.2f);
        recharge = Math.max(0, recharge-dt*1.75f);
        breakFlash = Math.max(0, breakFlash-dt*1.5f);
        recovery = Math.max(0, recovery-dt/.6f);
        rage = approach(rage, enraged || lastStand ? 1 : 0, dt, 7);
        critical = approach(critical, targetHealth < .25f ? 1 : 0, dt, 8);
        cast = approach(cast, charge, dt, 14);
        heartbeat = approach(heartbeat, period(targetHealth, lastStand), dt, 8);
        cycles += dt/heartbeat;
        float t = cycle(cycles);
        beat = bell((t-.12f)/.085f)+.46f*bell((t-.30f)/.067f);
        flow += dt*((phase==2 ? 1.4 : 1)+rage*.75+(phase==4 ? critical*.6 : 0));
        blink = bell((age-nextBlink)/.068f);
        if (age > nextBlink+.23f) nextBlink += interval();
        wing = approach(wing, (float)Math.sin(flow*1.9)*.045f, dt, 6);
    }
    private static float approach(float from, float to, float dt, float speed) {
        float value = from + (to-from)*(float)(1-Math.exp(-speed*dt));
        return Math.abs(value-to) < .00001f ? to : value;
    }
    public static float clamp(float value) {
        return Float.isFinite(value) ? Math.clamp(value, 0f, 1f) : 0;
    }
}
