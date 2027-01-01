package com.bich.shenron.reborn.monster.ai;

import java.util.UUID;
import static com.bich.shenron.reborn.monster.ai.Action.*;

/** Soft preferences tied to a visible target, with a bounded number of links. */
final class ComboPlanner {
    enum Step { NONE, PURSUE, GROUND, WAIT_ORB, CRYSTAL_LASER, COUNTER, TACTIC }
    Step step = Step.NONE;
    private UUID who;
    private long deadline, nextCombo;
    private int chain;
    private Action follow, opener;

    private void enter(Step next, UUID target, long now, int ticks) {
        who = target;
        step = next;
        deadline = now + ticks;
    }

    void cancel(long now) {
        if (step != Step.NONE) nextCombo = now + 12;
        step = Step.NONE;
        who = null;
        chain = 0;
        follow = opener = null;
    }

    void review(long now, UUID id, int phase, boolean ground, boolean threatened, double distance) {
        if (step != Step.NONE && (!who.equals(id) || now > deadline || distance > 68
                || ground && step != Step.GROUND && !(step == Step.TACTIC && follow.melee())
                || step == Step.COUNTER && !threatened
                || step == Step.TACTIC && phase < follow.minPhase)) cancel(now);
        if (id != null && threatened && step == Step.NONE && now >= nextCombo) {
            enter(Step.COUNTER, id, now, 45);
        }
    }

    void committed(Action action, UUID id, long now) {
        if (id.equals(who) && now <= deadline && wants(action)) deadline = now + Math.max(75, action.duration + 12);
        else if (step != Step.NONE && step != Step.WAIT_ORB) cancel(now);
    }

    void executed(Action action, UUID id, int phase, long now) {
        boolean matches = id.equals(who) && now <= deadline;
        if (action == RAIN) {
            if (phase == 3 && step == Step.NONE && now >= nextCombo) {
                chain = 1;
                opener = RAIN;
                enter(Step.WAIT_ORB, id, now, 90);
            }
            return;
        }
        if (action == ORB) {
            if (matches && step == Step.WAIT_ORB || phase >= 2 && step == Step.NONE && now >= nextCombo) {
                if (!matches) { chain = 0; opener = ORB; }
                chain++;
                enter(Step.CRYSTAL_LASER, id, now, 65);
            }
            return;
        }
        if (!matches || opener == null) {
            if (now < nextCombo || step == Step.WAIT_ORB) return;
            opener = action;
            chain = 0;
        }
        if (++chain >= max(phase)) { cancel(now); return; }
        follow = switch (action) {
            case FIREBALL, PREDATORS_FEINT -> BITE;
            case BITE -> BUFFET;
            case BUFFET -> SWEEP;
            case VOID_STRAFING_RUN, ABYSSAL_SWEEP -> PLASMA;
            case CRYSTAL_RESONANCE -> ABYSSAL_SWEEP;
            case ETERNITY_CROSS -> ECLIPSE_DIVE;
            case LASER -> opener == RAIN ? ECLIPSE_DIVE : PLASMA;
            case ECLIPSE_DIVE -> GALE;
            default -> null;
        };
        if (action == VOID_CYCLONE) enter(Step.WAIT_ORB, id, now, 74);
        else if (action == FRACAS) enter(Step.GROUND, id, now, 80);
        else if (action == PLASMA && opener != CRYSTAL_RESONANCE) enter(Step.PURSUE, id, now, 62);
        else if (follow != null) enter(Step.TACTIC, id, now, 70);
        else cancel(now);
    }

    static int max(int phase) { return phase == 1 ? 3 : phase == 2 ? 4 : 6; }

    boolean wants(Action action) {
        return switch (step) {
            case PURSUE -> action == BITE;
            case COUNTER -> action == GALE || action == CRYSTAL_RESONANCE || action == FIREBALL;
            case GROUND -> action.melee();
            case CRYSTAL_LASER -> action == LASER;
            case TACTIC -> action == follow || opener == ETERNITY_CROSS && follow == GALE && action == FALL_OF_ETERNITY;
            default -> false;
        };
    }

    boolean awaitingOrb(UUID id, long now) {
        return step == Step.WAIT_ORB && id.equals(who) && now <= deadline;
    }
}
