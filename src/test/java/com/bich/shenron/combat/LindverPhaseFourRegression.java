package com.bich.shenron.combat;

import java.util.UUID;
import static com.bich.shenron.combat.LindverPhaseFourRules.BodyAction.*;

/** Run without the game; exercises production link policy, not Minecraft event dispatch. */
public final class LindverPhaseFourRegression {
    private static int checks;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        // Slow disk/chunk loading cannot be mistaken for a dead body, however long it takes.
        for (int tick = 0; tick < 10000; tick++) {
            check(LindverPhaseFourRules.resolve(true, false, false, tick) == LOAD,
                    "Unloaded identity must survive without duplication");
            check(!LindverPhaseFourRules.retireOrphan(tick, 100, false),
                    "Do not delete the body before owner entity data loads");
        }
        for (int tick = 0; tick < 100; tick++) {
            check(LindverPhaseFourRules.resolve(true, false, true, tick) == LOAD,
                    "Allow entity join callbacks a grace interval");
            check(!LindverPhaseFourRules.retireOrphan(tick, 100, true),
                    "Owner can join after the body");
        }
        check(LindverPhaseFourRules.resolve(true, false, true, 100) == REPLACE,
                "Confirmed missing saved body can recover");
        check(LindverPhaseFourRules.resolve(false, false, false, 0) == CREATE,
                "New phase has no saved body to load");
        check(LindverPhaseFourRules.retireOrphan(100, 100, true),
                "Confirmed orphan is retired instead of attacking independently");
        for (int tick : new int[]{0, 99, 100, 10000})
            check(LindverPhaseFourRules.resolve(true, true, true, tick) == READY,
                    "Loaded body always wins over replacement timeout");
        UUID oldBody = UUID.randomUUID(), replacement = UUID.randomUUID();
        check(LindverCombatRules.shouldRetireLinkedAvatar(true, replacement, oldBody),
                "A stale late-loaded body cannot reconnect to the replacement link");
        check(!LindverCombatRules.shouldRetireLinkedAvatar(true, replacement, replacement),
                "Current reciprocal identity stays active");
        check(LindverCombatRules.shouldRetireLinkedAvatar(false, replacement, replacement),
                "Phase exit invalidates the old body");
        // Owner HP is authoritative: mirrored HP supports threshold skills and client health HUDs.
        for (float hp : new float[]{3000, 1500, 900, 899, 1, 0}) {
            float mirror = LindverPhaseFourRules.mirroredHealth(hp, 3000);
            check(mirror == hp, "No avatar HP reset or extra HP pool");
            check((mirror / 3000.0F < 0.30F) == (hp / 3000.0F < 0.30F),
                    "Low-health skill threshold follows owner");
        }
        check(LindverPhaseFourRules.mirroredHealth(3000, 1000) == 1000, "Clamp during attribute migration");
        check(LindverPhaseFourRules.mirroredHealth(Float.NaN, 3000) == 0, "Reject nonfinite HP");
        check(LindverPhaseFourRules.mirroredHealth(1, Float.POSITIVE_INFINITY) == 0, "Reject invalid maximum");
        check(LindverPhaseFourRules.mirroredHealth(-5, 3000) == 0, "No negative body HP");
        check(!LindverCombatRules.damageGateActive(false, 100, 100, 40), "Canceled linked hit consumes no interval");
        check(LindverCombatRules.damageGateActive(true, 139, 100, 40), "Accepted hit locks next 39 ticks");
        check(!LindverCombatRules.damageGateActive(true, 140, 100, 40), "Damage interval ends at tick 40");
        check(LindverCombatRules.scaleMeleeBase(30, 36) == 30, "Native Lindver skill base remains unchanged");
        System.out.println("PASS: " + checks + " Phase 4 policy assertions; Minecraft integration not exercised.");
    }
}
