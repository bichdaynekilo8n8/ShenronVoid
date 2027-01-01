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
            double score = SkillScorer.score(a, c, p, now, combo.wants(a), penalty);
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

    static void phaseChanged(Map<String, Long> clocks, int phase, long now) {
        int previous = clocks.getOrDefault("scheduler_phase", (long)phase).intValue();
        if (previous != phase && previous >= 1 && previous <= 3) {
            double ratio = Config.cooldownScale(phase) / Config.cooldownScale(previous);
            clocks.replaceAll((key, until) -> key.equals("scheduler_phase") || until <= now ? until
                    : now + Math.max(1, Math.round((until - now) * ratio)));
        }
        clocks.put("scheduler_phase", (long)phase);
    }

    static long recovery(Map<String, Long> clocks, Action a, long now, double scale, boolean deployed, int phase) {
        int rest = phase == 1 ? 30 : phase == 2 ? 15 : 4;
        long until = now + (deployed ? Math.max(2, Math.round(rest * scale)) : State.interval(phase));
        clocks.merge("dragon_skill", until, Math::max);
        if (deployed) {
            clocks.put("combo", until);
            int lane = switch (a.lane) {
                case HEAVY -> 70;
                case DEFENSE -> 35;
                case REACTION -> 18;
                default -> 20;
            };
            clocks.merge(a.lane.name(), now + Math.round(lane * scale * Config.cooldownScale(phase)), Math::max);
        }
        return until;
    }
}
