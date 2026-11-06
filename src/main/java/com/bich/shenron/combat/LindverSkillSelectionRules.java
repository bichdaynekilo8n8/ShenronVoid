package com.bich.shenron.combat;

/** Pure weighted AI selector: stable order is part of the combat contract. */
public final class LindverSkillSelectionRules {
    private LindverSkillSelectionRules() { }

    public static int eligibleWeight(int base, int eligibility, boolean offCooldown) {
        return eligibility > 0 && offCooldown ? Math.max(0, base) : 0;
    }

    public static int totalWeight(int... weights) {
        int sum = 0;
        for (int weight : weights) sum = Math.addExact(sum, Math.max(0, weight));
        return sum;
    }

    /** A roll selects exactly one nonzero channel; -1 means no eligible action. */
    public static int choose(int roll, int... weights) {
        if (roll < 0 || roll >= totalWeight(weights)) return -1;
        for (int i = 0; i < weights.length; i++) {
            int weight = Math.max(0, weights[i]);
            if (roll < weight) return i;
            roll -= weight;
        }
        return -1;
    }
}
