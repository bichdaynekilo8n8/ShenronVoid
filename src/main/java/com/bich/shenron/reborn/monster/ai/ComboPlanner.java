package com.bich.shenron.reborn.monster.ai;

import java.util.UUID;
import static com.bich.shenron.reborn.monster.ai.Action.*;

final class ComboPlanner {
    enum Step { NONE, INTERCEPT, GROUND, TAKEOFF, WAIT_ORB, CRYSTAL_LASER, BARRAGE, DEFEND, COUNTER, GALE_SHOT, STRAFE, PURSUE, TAIL, VOID_LASER, WRATH, DIVE, EXIT }
    Step step = Step.NONE;
    private UUID who;
    private long deadline, nextCombo, entered;

    private void enter(Step next, UUID target, long now, int ticks) {
        who = target;
        step = next;
        entered = now;
        deadline = now + ticks;
    }

    void cancel(long now) {
        if (step != Step.NONE) nextCombo = now + 42;
        step = Step.NONE;
        who = null;
    }

    void review(long now, UUID id, int phase, boolean ground, boolean sky, boolean threatened, double distance) {
        if (id == null || now > deadline || !id.equals(who) || switch (step) {
            case INTERCEPT -> !sky || phase < 2 || distance > 70;
            case GROUND, TAIL, TAKEOFF -> !ground;
            case WAIT_ORB, CRYSTAL_LASER, BARRAGE, WRATH, DIVE -> phase != 3 || ground || distance > 65;
            case VOID_LASER, GALE_SHOT, STRAFE, PURSUE -> phase < 2 || ground || distance > 65;
            case DEFEND, COUNTER -> !threatened || ground;
            default -> false;
        }) cancel(now);
        if (id == null || ground || phase < 2) return;
        if (step == Step.STRAFE && now-entered >= 22) enter(Step.PURSUE,id,now,50);
        if (threatened && now >= nextCombo && step == Step.NONE) enter(Step.DEFEND, id, now, 66);
        else if (step == Step.DEFEND && distance < 32) enter(Step.COUNTER, id, now, 50);
    }

    // A valid approach may start just before the plan expires. Only the committed step
    // can finish on this extension. A cancelled skill will discard the plan.
    void committed(Action a, UUID id, long now) {
        if (id.equals(who) && now <= deadline && wants(a)) deadline = now + 90;
        else if (step != Step.NONE) cancel(now);
    }

    void wrath(UUID id, long now) {
        if (step == Step.NONE && now >= nextCombo) enter(Step.WRATH,id,now,85);
    }

    void executed(Action a, UUID id, int phase, boolean sky, long now) {
        boolean matches = id.equals(who) && now <= deadline;
        if (a == RAIN || a == ORB) {
            if (a == ORB && phase >= 2 && step == Step.NONE && now >= nextCombo) {
                enter(Step.VOID_LASER,id,now,78);
                return;
            }
            if (phase != 3) return;
            if (a == RAIN && step == Step.NONE && now >= nextCombo) enter(Step.WAIT_ORB, id, now, 110);
            else if (a == ORB && matches && step == Step.WAIT_ORB) enter(Step.CRYSTAL_LASER, id, now, 78);
            return;
        }
        if (matches && step == Step.COUNTER && a == GALE) enter(Step.GALE_SHOT,id,now,68);
        else if (matches && step == Step.WRATH && a == PLASMA) enter(Step.DIVE,id,now,82);
        else if (matches && step == Step.GROUND && a == BUFFET) enter(Step.TAIL,id,now,62);
        else if (matches && step == Step.TAIL && a == SWEEP) enter(Step.TAKEOFF,id,now,25);
        else if (matches && (step == Step.COUNTER || step == Step.GALE_SHOT || step == Step.PURSUE
                || step == Step.VOID_LASER || step == Step.DIVE && a == BITE)) enter(Step.EXIT, id, now, 32);
        else if (matches && step == Step.CRYSTAL_LASER && a == LASER) enter(Step.BARRAGE, id, now, 75);
        else if (matches && step == Step.GROUND && a.melee()) enter(Step.TAKEOFF, id, now, 25);
        else if (a == FIREBALL && phase >= 2 && now >= nextCombo) enter(Step.STRAFE,id,now,54);
        else if (a == FRACAS) enter(Step.GROUND, id, now, 230);
        else if (phase >= 2 && a == PLASMA && sky && now >= nextCombo) enter(Step.INTERCEPT, id, now, 78);
        else cancel(now);
    }

    boolean wants(Action a) {
        return switch (step) {
            case INTERCEPT, PURSUE -> a == BITE;
            case GALE_SHOT -> a == FIREBALL;
            case TAIL -> a == SWEEP;
            case DIVE -> a == BITE || a == FRACAS;
            case COUNTER -> a == BITE || a == GALE || a == FIREBALL;
            case GROUND -> a.melee();
            case VOID_LASER, CRYSTAL_LASER -> a == LASER;
            case BARRAGE, WRATH -> a == PLASMA;
            default -> false;
        };
    }

    boolean awaitingOrb(UUID id, long now) {
        return step == Step.WAIT_ORB && id.equals(who) && now <= deadline;
    }
}
