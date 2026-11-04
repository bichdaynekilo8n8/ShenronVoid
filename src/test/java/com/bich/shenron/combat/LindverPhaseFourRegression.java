package com.bich.shenron.combat;

import java.util.UUID;
import static com.bich.shenron.combat.LindverPhaseFourRules.BodyAction.*;

/** Production encounter policy; no Minecraft integration is claimed. */
public final class LindverPhaseFourRegression {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        UUID body = UUID.randomUUID(), other = UUID.randomUUID();
        check(LindverPhaseFourRules.resolve(false, false) == CREATE, "Initial creation");
        check(LindverPhaseFourRules.resolve(true, true) == READY, "Existing boss");
        for (int tick = 0; tick < 100000; tick++)
            check(LindverPhaseFourRules.resolve(true, false) == LOAD,
                    "Never replace an absent UUID merely because time elapsed");
        check(!LindverPhaseFourRules.canAdvance(true, body, body, false), "Unload/discard is not death");
        check(!LindverPhaseFourRules.canAdvance(true, body, other, true), "Other Lindver cannot advance encounter");
        check(!LindverPhaseFourRules.canAdvance(false, body, body, true), "No repeated phase advance");
        check(!LindverPhaseFourRules.canAdvance(true, null, body, true), "No unclaimed death");
        check(LindverPhaseFourRules.canAdvance(true, body, body, true), "Confirmed exact death advances");
        check(LindverCombatRules.damageGateActive(true, 139, 100, 40), "40-tick incoming gate");
        check(!LindverCombatRules.damageGateActive(true, 140, 100, 40), "Gate opens at 40 ticks");
        check(LindverCombatRules.scaleMeleeBase(30, 36) == 30, "Native attack baseline");
        System.out.println("PASS: " + checks + " encounter policy assertions.");
    }
}
