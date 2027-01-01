package com.bich.shenron.reborn.monster.ai;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Predicate;

final class UtilityAI {
    private static final Action[] ACTIONS = Action.values();
    private final EnumMap<Action, Long> history = new EnumMap<>(Action.class);
    private Action last;
    final EnumMap<Action, Double> scores = new EnumMap<>(Action.class);

    Action choose(SkillScorer.Context c, CombatMemory.Profile p, ComboPlanner combo, long now,
                  Predicate<Action> ready, boolean debug) {
        scores.clear();
        double highest = Double.NEGATIVE_INFINITY;
        Action best = null;
        for (Action a : ACTIONS) {
            if (!SkillScorer.legal(a, c) || !ready.test(a)) continue;
            double recent = Math.max(0, 1 - (now - history.getOrDefault(a, now - 480)) / 480.0);
            double penalty = (a == last ? 21 : 8)*recent;
            if (combo.step == ComboPlanner.Step.COUNTER && a == Action.GALE
                    || combo.step == ComboPlanner.Step.GROUND && a == Action.BUFFET) penalty -= 12;
            double variation = Math.sin((now / 5 + a.ordinal()*31)*1.719)*1.2;
            double score = SkillScorer.score(a, c, p, now, combo.wants(a), penalty) + variation;
            if (debug) scores.put(a, Math.round(score*10)/10.0);
            if (score > highest) {
                highest = score;
                best = a;
            }
        }
        return best;
    }

    void used(Action a, long now) {
        last = a;
        history.put(a, now);
    }

    static boolean ready(Map<String, Long> clocks, Action a, long now, boolean chain) {
        return now >= clocks.getOrDefault("dragon_skill", 0L)
                && now >= clocks.getOrDefault(a.key, 0L)
                && now >= clocks.getOrDefault(chain ? "combo" : a.lane.name(), 0L);
    }

    static long recovery(Map<String, Long> clocks, Action a, long now, double scale, int heavy, boolean done,int phase) {
        double base=!done?22:a==Action.FALL_OF_ETERNITY?160:
                a.lane==Action.Lane.HEAVY || a.goldenWindow() ? (phase==1?55:phase==2?43:34) : 17;
        long until=now+Math.max(10,Math.round(base*scale));
        clocks.put("dragon_skill", until);
        clocks.put("combo", until + 5);
        int lane = switch (a.lane) {
            case HEAVY -> Math.min(85,heavy);
            case DEFENSE -> 62;
            case REACTION -> 30;
            default -> 38;
        };
        clocks.put(a.lane.name(), done ? Math.max(until, now + Math.round(lane*scale*Config.cooldownScale(phase))) : until);
        return until;
    }
}
