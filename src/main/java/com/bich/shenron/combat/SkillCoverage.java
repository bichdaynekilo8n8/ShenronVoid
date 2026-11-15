package com.bich.shenron.combat;

import java.util.HashMap;
import java.util.Map;

/** One-shot coverage over an already eligible, tactically scored pool. No cast scheduling. */
public final class SkillCoverage {
    public static final int MAX_MISSES = 4;
    private final Map<String, Integer> uses = new HashMap<>(), misses = new HashMap<>();

    public int uses(String skill) { return uses.getOrDefault(skill, 0); }
    public int misses(String skill) { return misses.getOrDefault(skill, 0); }
    public void restore(String skill, int used, int missed) {
        uses.put(skill, Math.max(0, used));
        misses.put(skill, Math.max(0, Math.min(MAX_MISSES, missed)));
    }
    public java.util.Set<String> skills() {
        var keys = new java.util.HashSet<>(uses.keySet()); keys.addAll(misses.keySet()); return keys;
    }
    public void started(String skill) {
        uses.put(skill, Math.min(Integer.MAX_VALUE - 1, uses(skill)) + 1);
        misses.remove(skill);
    }

    /** Returns an override, or -1 to run the original selector unchanged.
     * Rare openings are reserved immediately. Overdue candidates compete by tactical score.
     * A failed start retains its debt; only started() discharges it.
     */
    public int choose(String[] skills, int[] weights, boolean[] rare) {
        int best = -1;
        double score = -1;
        boolean urgent = false;
        for (int i = 0; i < skills.length; i++) {
            if (weights[i] <= 0 || uses(skills[i]) > 0) continue;
            boolean due = rare[i] || misses(skills[i]) >= MAX_MISSES;
            double utility = weights[i] * (1 + .4 * misses(skills[i]));
            if ((due && !urgent) || (due == urgent && utility > score)) {
                best = i; score = utility; urgent = due;
            }
        }
        // Count actual decision opportunities, never cooling-down/ineligible skills.
        for (int i = 0; i < skills.length; i++) {
            if (weights[i] > 0 && uses(skills[i]) == 0)
                misses.put(skills[i], Math.min(MAX_MISSES, misses(skills[i]) + 1));
        }
        if (urgent) return best;
        int originalBest=0;
        for(int weight:weights)originalBest=Math.max(originalBest,weight);
        return best>=0 && score>originalBest ? best : -1;
    }
}
