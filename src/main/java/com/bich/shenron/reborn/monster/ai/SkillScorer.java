package com.bich.shenron.reborn.monster.ai;

import static com.bich.shenron.reborn.monster.ai.Action.*;

final class SkillScorer {
    record Context(int phase, double distance, double dy, double angle, double chance, boolean grounded,
                   boolean flying, boolean blocking, boolean ranged, boolean open, boolean floor,
                   boolean grab, boolean bitePath, boolean groundMode, boolean frontWing, boolean tail,
                   int cluster, double pressure, boolean danger, boolean edge, double adaptation, double aggression) {}

    static boolean legal(Action a, Context c) {
        double d = c.distance, y = Math.abs(c.dy);
        if (a.melee()) return y <= 6 && (a == BUFFET ? c.frontWing : c.tail);
        if (c.groundMode || c.phase<a.minPhase || d>DomainAwareness.REACH) return false;
        if (c.danger && a!=PREDATORS_FEINT && a!=FIREBALL && a!=VOID_STRAFING_RUN) return false;
        return switch (a) {
            case FIREBALL -> d >= 8 && d <= 78 && c.angle > .36;
            case BITE -> c.bitePath && d >= 11 && d <= 37 && c.angle > .68 && y <= 23;
            case RAPT -> !c.edge && c.grab && c.open && c.grounded && d < 49 && c.angle > -.25;
            case FRACAS -> c.floor && c.open && c.grounded && d < 48 && c.angle > -.35;
            case GALE -> d <= 34 && y < 21 && c.angle > -.2;
            case PLASMA -> d >= 12 && d <= 65 && c.angle > -.15;
            case LASER -> c.phase >= 2 && d >= 10 && d <= 52 && c.angle > .05;
            case VOID_STRAFING_RUN -> d>=30 && d<=85 && c.angle>-.30;
            case ECLIPSE_DIVE -> d>=22 && d<=80 && c.floor && c.open && !c.edge && c.angle>.25;
            case CRYSTAL_RESONANCE, ETERNITY_CROSS -> d>=23 && d<=85 && c.floor && c.open && !c.edge;
            case VOID_CYCLONE -> d>=25 && d<=76 && y<57 && c.open && c.floor && !c.edge;
            case ABYSSAL_SWEEP -> d>=27 && d<=85 && c.angle>.20;
            case PREDATORS_FEINT -> d>=27 && d<=77 && c.angle>.14;
            case FALL_OF_ETERNITY -> d>=22 && c.floor && !c.edge;
            default -> false;
        };
    }

    static double score(Action a, Context c, CombatMemory.Profile p, long now, boolean combo, double repetition) {
        double base = switch (a) {
            case FIREBALL -> c.phase == 1 ? 22 : 13;
            case BUFFET, SWEEP -> 39;
            case RAPT -> 16;
            case BITE -> 19;
            case GALE -> 17;
            case FALL_OF_ETERNITY -> 58;
            case CRYSTAL_RESONANCE, ETERNITY_CROSS -> 21;
            case VOID_STRAFING_RUN, ECLIPSE_DIVE -> 19;
            default -> c.phase == 1 ? 11 : 18;
        };
        double group = Math.min(3, c.cluster);
        double context = switch (a) {
            case FIREBALL -> (c.distance > 36 ? 9 : 0) + (c.ranged ? 5 : 0);
            case BITE -> (c.flying ? 14 : 2) + 9*c.angle;
            case BUFFET -> 7*group + (c.blocking ? 6 : 0);
            case SWEEP -> (c.angle < -.4 ? 19 : 0) + 5*group;
            case RAPT -> (c.blocking ? 13 : 2) + 13*c.pressure;
            case FRACAS -> 10*group + 16*c.pressure;
            case GALE -> 8*group + (c.edge || c.distance < 14 ? 13 : 0);
            case PLASMA -> (c.flying ? 22 : 0) + (c.ranged ? 8 : 0) + 4*group;
            case LASER, ABYSSAL_SWEEP -> c.pressure*21 + (c.ranged ? 9 : 1);
            case VOID_STRAFING_RUN -> 9*group+12*p.camp+7*p.heal+(c.ranged?7:0);
            case ECLIPSE_DIVE -> 8*c.angle+6*group;
            case CRYSTAL_RESONANCE, ETERNITY_CROSS -> 23*p.crystal+6*group;
            case VOID_CYCLONE -> 13*group+12*p.camp;
            case PREDATORS_FEINT -> 19*Math.abs(p.dodge)+12*p.shield+16*p.blast-11;
            default -> 0;
        };
        // Wind-up and area matter: a broad shockwave tolerates more lateral error than a jaw strike.
        double probability = switch (a) {
            case BITE, RAPT -> c.chance + .18*c.angle - .25*Math.abs(p.dodge);
            case FRACAS -> c.chance + .14*group - .18*p.flight;
            case FIREBALL -> c.chance - .22*p.airborne - .13*p.shield;
            case PLASMA -> c.chance + .09*group + .12*Math.abs(p.dodge);
            case LASER -> c.chance + .16*p.camp - .2*p.airborne - .22*p.cover;
            case GALE -> c.chance + .1*group + .1*c.angle;
            default -> c.chance + .1*p.blind;
        };
        double hit = 15*Math.clamp(probability,.05,1);
        double tactical = (combo ? 36 : 0) + (a == RAPT || a == BITE || a == FRACAS ? 6*(c.aggression - 1) : 0);
        double adaptation = c.adaptation*(12*p.success(a, now) + switch (a) {
            case RAPT -> 9*p.shield + 7*p.heal;
            case BITE -> 12*p.flight + 9*p.orb;
            case BUFFET, SWEEP -> 10*p.close + 12*p.blind;
            case GALE -> 9*p.blast + 12*p.crystal + 8*p.orb;
            case PLASMA -> 10*p.airborne + 7*Math.abs(p.dodge);
            case LASER -> 11*p.heal + 9*p.ranged;
            default -> 3*p.ranged;
        });
        double risk = (a == FRACAS || a == RAPT ? 16*p.blast + Math.max(0, c.distance - 27)*.55 : 0)
                + (a == FIREBALL && c.blocking ? 7 : 0) + (a == RAPT ? 6*group : 0);
        double travel = switch (a) {
            case RAPT, LASER -> Math.abs(c.distance-20);
            case FRACAS -> Math.abs(c.distance-19);
            case GALE -> Math.abs(c.distance-15);
            case PLASMA -> Math.abs(c.distance-25);
            default -> 0;
        };
        return base + context + hit + tactical + adaptation - repetition - risk
                - travel*.32-(a.movingCast()?Math.max(0,.70-c.angle)*14:0) - Math.max(0, .65-c.angle)*(a.melee() ? 0 : 6);
    }
}
