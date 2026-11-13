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

    /** Context scores win; eligible-but-skipped moves get a bounded coverage guarantee. */
    public static int choosePriority(int[] weights, int[] missedOffers) {
        if (weights == null || missedOffers == null || weights.length != missedOffers.length)
            return -1;
        int winner = -1;
        double best = -1;
        boolean urgent = false;
        int longestWait = -1;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] <= 0) continue;
            int misses = Math.max(0, Math.min(4096, missedOffers[i]));
            boolean starving = misses >= 12;
            if (urgent && !starving) continue;
            double priority = weights[i] * (1.0D + Math.min(12, misses) * 0.12D);
            // Oldest eligible action wins among overdue actions. Comparing
            // only base weight would starve rare moves indefinitely.
            if ((starving && !urgent) || winner < 0
                    || (starving && urgent && misses > longestWait)
                    || (starving == urgent && misses == longestWait && priority > best)
                    || (!starving && !urgent && priority > best)) {
                winner = i;
                best = priority;
                urgent = starving;
                longestWait = misses;
            }
        }
        return winner;
    }
}
