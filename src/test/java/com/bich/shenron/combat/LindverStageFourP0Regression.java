package com.bich.shenron.combat;

import java.util.UUID;

/** No Minecraft bootstrap required; full in-game verification is separate. */
public final class LindverStageFourP0Regression {
    private static int checks;
    private LindverStageFourP0Regression() { }
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }

    public static void main(String[] args) {
        int[] weights = {1250, 460, 280, 620, 420, 780, 720, 650,
                420, 380, 150, 300, 260, 1100};
        int[] missed = new int[14];
        boolean[] selected = new boolean[14];
        for (int cast = 0; cast < 400; cast++) {
            int action = LindverSkillSelectionRules.choosePriority(weights, missed);
            check(action >= 0 && action < 14, "one valid action per cast");
            selected[action] = true;
            for (int i = 0; i < 14; i++) missed[i] = i == action ? 0 : Math.min(4096, missed[i] + 1);
        }
        for (int i = 0; i < 14; i++) check(selected[i], "all 14 eligible channels: " + i);
        check(LindverSkillSelectionRules.choosePriority(new int[14], missed) == -1,
                "cooldown/eligibility must block all skills");
        int[] tiny = {5000, 1, 0};
        check(LindverSkillSelectionRules.choosePriority(tiny, new int[]{0, 12, 12}) == 1,
                "rare eligible skills eventually win");
        check(LindverSkillSelectionRules.choosePriority(tiny, new int[]{0, 0, 12}) == 0,
                "never force a disabled skill");

        check(LindverPhaseFourRules.orphanExpired(600), "bound orphan grace");
        check(!LindverPhaseFourRules.orphanExpired(599), "allow owner loading");
        UUID body = UUID.randomUUID(), other = UUID.randomUUID();
        check(LindverPhaseFourRules.canAdvance(true, body, body, true), "real death receipt");
        check(!LindverPhaseFourRules.canAdvance(true, body, other, true), "no duplicate owner/body");
        check(!LindverPhaseFourRules.canAdvance(false, body, body, true), "once-only Phase 5");
        check(LindverPhaseFourRules.restoredVitality(450, 3000, 1) == 450,
                "rebuilt linked body preserves depleted HP");
        check(LindverPhaseFourRules.restoredVitality(0, 2500, 0) == 0,
                "rebuilt linked body does not regenerate spent shield");
        check(LindverPhaseFourRules.restoredVitality(5000, 2500, 0) == 2500,
                "restored shield cannot exceed Phase 4 maximum");

        int laserHits = 0;
        for (long tick = 0; tick <= 180; tick++) {
            if (LindverUltimateLaserRules.pulse(tick)) laserHits++;
            if (tick < 100) check(!LindverUltimateLaserRules.firing(tick), "charge cannot damage");
        }
        check(laserHits == 6, "six server-only laser pulses");
        check(LindverUltimateLaserRules.mustCancelForTarget(120, false, true),
                "dead target cancels firing beam");
        check(LindverUltimateLaserRules.mustCancelForTarget(75, true, false),
                "escaped charge range cancels");
        check(!LindverUltimateLaserRules.mustCancelForTarget(120, true, false),
                "locked shot never homes after release");
        double[][] axes = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        check(LindverUltimateLaserRules.intersects(new double[]{0, 0, 18}, axes, 36,
                new double[]{-0.4, -0.4, 20}, new double[]{0.4, 0.4, 21}),
                "beam visual matches collision prism");
        check(!LindverUltimateLaserRules.intersects(new double[]{0, 0, 18}, axes, 36,
                new double[]{5, -0.4, 20}, new double[]{6, 0.4, 21}),
                "safe dodge lane outside the beam");

        UUID caster = UUID.randomUUID();
        check(LindverPassiveRules.firstHitOfCast(4, 3), "+8 first successful hit");
        check(!LindverPassiveRules.firstHitOfCast(4, 4), "no double Rage");
        check(LindverPassiveRules.nextMark(6, 200, 10, caster, caster, 11) == 7,
                "seventh mark bursts");
        check(LindverPassiveRules.nextMark(4, 200, 10, caster, caster, 200) == 1,
                "200-tick expiration");
        check(LindverPassiveRules.burstDamage(1000, 500) == 90,
                "18 percent of missing HP");
        check(LindverPassiveRules.missingHealthPercent(1500, 3000) == 50,
                "one percent acceleration per missing percent");
        check(LindverCombatRules.damageGateActive(true, 130, 100, 40),
                "40-tick incoming gate");
        check(!LindverCombatRules.damageGateActive(true, 140, 100, 40),
                "damage gate opens on tick 40");
        System.out.println("Lindver Stage 4 P0: PASS (" + checks + " checks)");
    }
}
