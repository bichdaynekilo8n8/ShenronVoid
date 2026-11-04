package com.bich.shenron.hud.client;

/** Frame-rate independent presentation only. Never changes authoritative combat values. */
public final class LindverHudMotion {
    public float health, armor, trail, hitFlash, breakFlash, age;
    private float targetHealth, targetArmor, trailDelay;

    public LindverHudMotion(float hp, float shield) {
        health = trail = targetHealth = clamp(hp);
        armor = targetArmor = clamp(shield);
    }

    public void observe(float hp, float shield) {
        hp = clamp(hp); shield = clamp(shield);
        if (hp < targetHealth - .001f) { hitFlash = 1; trailDelay = .24f; }
        if (shield < targetArmor - .001f) hitFlash = Math.max(hitFlash, .65f);
        if (shield <= 0 && targetArmor > 0) breakFlash = 1;
        targetHealth = hp; targetArmor = shield;
        if (hp <= 0) health = 0;
    }

    public void advance(float delta) {
        float dt = Float.isFinite(delta) ? Math.max(0, Math.min(.1f, delta)) : 0;
        age += dt;
        health = approach(health, targetHealth, dt, 16);
        armor = approach(armor, targetArmor, dt, 13);
        trailDelay = Math.max(0, trailDelay - dt);
        if (trailDelay == 0) trail = approach(trail, health, dt, 4);
        trail = Math.max(health, trail);
        hitFlash = Math.max(0, hitFlash - dt * 3.5f);
        breakFlash = Math.max(0, breakFlash - dt * 1.5f);
    }

    private static float approach(float from, float to, float dt, float speed) {
        float value = from + (to - from) * (float) (1 - Math.exp(-speed * dt));
        return Math.abs(value - to) < .0005f ? to : value;
    }

    public static float clamp(float value) {
        return Float.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0;
    }
}
