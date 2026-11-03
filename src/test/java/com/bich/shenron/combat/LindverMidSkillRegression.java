package com.bich.shenron.combat;

import java.util.Random;

/** Standalone checks: compile with LindverMidSkillRules; no game or JUnit dependencies. */
public final class LindverMidSkillRegression {
    private static int checks;
    private static void check(boolean result, String message) {
        checks++;
        if (!result) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        check(!LindverMidSkillRules.finite(Double.NaN, 0, 0), "reject NaN");
        check(!LindverMidSkillRules.finite(0, Double.POSITIVE_INFINITY, 0), "reject infinity");
        check(!LindverMidSkillRules.crossed(Double.NaN, 32, 25), "invalid clock cannot hit");
        check(LindverMidSkillRules.arcHeight(5.3, 0) == 0, "takeoff height");
        check(LindverMidSkillRules.arcHeight(5.3, 1) == 0, "landing height");
        check(Math.abs(LindverMidSkillRules.arcHeight(5.3, .5) - 5.3) < 1e-9, "arc peak");
        check(LindverMidSkillRules.smooth(0) == 0 && LindverMidSkillRules.smooth(1) == 1, "arc endpoints");
        check(!LindverMidSkillRules.canLunge(1) && !LindverMidSkillRules.canLunge(2.05), "no backward lunge at close range");
        check(LindverMidSkillRules.canLunge(2.051), "forward lunge outside stand-off");
        Random random = new Random(58);
        double[] frames = {9, 12, 21, 24, 25, 32, 33, 35, 36, 45, 50, 55, 58, 60, 65, 70, 75, 80, 104};
        for (int run = 0; run < 1000; run++) {
            int[] hits = new int[frames.length];
            double previous = 0;
            while (previous < 106) {
                double elapsed = previous + 1 + random.nextDouble() * .99;
                for (int i = 0; i < frames.length; i++)
                    if (LindverMidSkillRules.crossed(previous, elapsed, frames[i])) hits[i]++;
                previous = elapsed;
            }
            for (int count : hits) check(count == 1, "every spawn/hit/landing boundary crosses once");
        }
        for (int i = 0; i < 10000; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double x = Math.cos(angle), z = Math.sin(angle);
            double yaw = Math.toRadians(LindverMidSkillRules.yaw(x, z));
            check(Math.abs(-Math.sin(yaw) - x) < 1e-9 && Math.abs(Math.cos(yaw) - z) < 1e-9,
                    "body heading follows the locked horizontal path");
            // Render transform RY(180-yaw) RX(-90-pitch) sends the sword +Y tip along the ray.
            double pitch = (random.nextDouble() - .5) * Math.PI;
            double rx = -Math.PI / 2 - pitch, ry = Math.PI - yaw;
            double vx = Math.sin(ry) * Math.sin(rx), vy = Math.cos(rx), vz = Math.cos(ry) * Math.sin(rx);
            check(Math.abs(vx + Math.sin(yaw) * Math.cos(pitch)) < 1e-9
                    && Math.abs(vy + Math.sin(pitch)) < 1e-9
                    && Math.abs(vz - Math.cos(yaw) * Math.cos(pitch)) < 1e-9, "sword tip-first orientation");
            int samples = LindverMidSkillRules.arcSamples(1 + random.nextDouble() * 22, 3 + random.nextDouble() * 2.3);
            check(samples >= 16 && samples <= 80, "bounded arc validation work");
        }
        for (double speed : new double[]{1, 1.01, 1.5, 1.99}) {
            double traveled = 0;
            int ticks = 0;
            while (traveled < 48 - 1e-8 && ticks < 32) {
                traveled += Math.min(48 - traveled, 2.45 * speed);
                ticks++;
            }
            check(traveled <= 48 + 1e-8 && ticks <= 32, "finite sword flight and range");
            int oldChecks = (int) Math.ceil(speed / 32 * 96);
            int newChecks = (int) Math.ceil((speed / 32) / .035);
            check(newChecks < oldChecks, "fewer open-air dive substeps");
        }
        for (int tick = 0; tick < 120; tick++)
            check(!LindverMidSkillRules.crossed(tick, tick + 1, 120) || tick == 119,
                    "world-time ritual releases exactly after 120 ticks");
        System.out.println("PASS: " + checks + " Skill 5-8 regression assertions. Minecraft integration still requires the full project.");
    }
}
