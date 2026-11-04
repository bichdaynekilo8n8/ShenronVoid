package com.bich.shenron.hud;

import com.bich.shenron.hud.client.LindverHudMotion;

/** No Minecraft bootstrap needed: run main() with the project JDK. */
public final class LindverHudMotionRegression {
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    private static LindverHudMotion run(int fps) {
        var m = new LindverHudMotion(1, 1);
        m.observe(.35f, .5f);
        for (int i = 0; i < fps; i++) m.advance(1f / fps);
        return m;
    }
    public static void main(String[] args) {
        var low = run(30); var high = run(144);
        check(Math.abs(low.health - high.health) < .002f, "HP smoothing depends on FPS");
        check(Math.abs(low.armor - high.armor) < .002f, "Armor smoothing depends on FPS");
        var m = new LindverHudMotion(.8f, 1);
        m.observe(.2f, 0); m.advance(.016f);
        check(m.trail > m.health && m.breakFlash > 0, "Damage trail / shatter missing");
        float age = m.age, armor = m.armor;
        m.advance(0);
        check(m.age == age && m.armor == armor, "Paused state advanced");
        for (int i = 0; i < 240; i++) m.advance(1f / 60);
        check(m.armor == 0 && m.breakFlash == 0, "Shattered armor must settle fully");
        m.observe(0, 0);
        check(m.health == 0, "Dead boss retains visible HP");
        m.observe(Float.NaN, Float.POSITIVE_INFINITY); m.advance(Float.NaN);
        check(Float.isFinite(m.health) && Float.isFinite(m.armor), "Invalid input leaked into render state");
        m.observe(1, 1);
        for (int i = 0; i < 240; i++) m.advance(1f / 60);
        check(m.health == 1 && m.armor == 1, "Healing / shield regeneration failed");
        System.out.println("PASS: 30/144 FPS, damage trail, shatter, pause, death, invalid input, recovery");
    }
}
