package com.bich.shenron.combat;

import static com.bich.shenron.combat.LindverWingFlightRules.Mode.*;
import java.util.Arrays;

/** Runs the production tick sampler, with arbitrary numbers of render-only reads between updates. */
public final class LindverSecondaryMotionRegression {
    private static final float CURRENT = 1;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void hover(LindverSecondaryMotion motion, double tick, boolean hidden, boolean blink, double yaw) {
        motion.updateTick(tick, HOVER, hidden, blink, .2, .1, yaw, 25, -10);
    }

    private record Trace(LindverSecondaryMotion motion, double[] samples) {}

    private static Trace run(int fps) {
        var motion = new LindverSecondaryMotion();
        double[] samples = new double[161 * 9];
        double x = 0, y = 0, yaw = 164;
        int nextTick = 0;
        for (int frame = 0; frame <= fps * 8; frame++) {
            double t = frame * 20.0 / fps;
            int tick = (int) t;
            for (; nextTick <= tick; nextTick++) {
                var mode = nextTick < 12 ? FOLDED : nextTick < 20 ? TAKEOFF : nextTick < 35 ? CLIMB
                        : nextTick < 49 ? HOVER : nextTick < 87 ? CRUISE : nextTick < 107 ? GLIDE
                        : nextTick < 118 ? DIVE : nextTick < 130 ? BRAKE : nextTick < 138 ? LAND : FOLDED;
                double step = switch (mode) {
                    case CRUISE -> nextTick < 62 ? .23 : .79 - (nextTick % 5) * .09;
                    case GLIDE -> .66;
                    case DIVE -> .94;
                    case BRAKE -> Math.max(.03, .84 - (nextTick - 118) * .08);
                    case FOLDED -> nextTick < 3 || nextTick >= 154 ? 0 : nextTick < 8 || nextTick >= 138 ? .14 : .42;
                    default -> 0;
                };
                x += step;
                if (mode == TAKEOFF || mode == CLIMB) y += .21;
                if (mode == DIVE) y -= .31;
                if (mode == CRUISE && nextTick > 69) yaw += 6.1;
                double priorPhase = motion.flightTime(CURRENT);
                motion.samplePosition(nextTick, mode, false, !mode.airborne(), true, false, 1, x, y, 0, yaw, 0, 0);
                double change = motion.flightTime(CURRENT) - priorPhase;
                if (nextTick > 0) check(change >= .033 && change < .062, "mode switch or lag reset the flight phase");
                int index = nextTick * 9;
                samples[index] = motion.flightTime(.63F);
                samples[index + 1] = motion.bodyPitch(.63F);
                samples[index + 2] = motion.bodyRoll(.63F);
                samples[index + 3] = motion.tailPitch(0, .63F);
                samples[index + 4] = motion.tailYaw(10, .63F);
                samples[index + 5] = motion.tailRoll(8, .63F);
                samples[index + 6] = motion.wingPitch(0, .63F);
                samples[index + 7] = motion.wingRoll(3, -1, .63F);
                samples[index + 8] = motion.gaitPhase(.63F);
            }
            float partial = (float) (t - tick);
            for (int i = 0; i < 11; i++)
                check(Float.isFinite(motion.tailPitch(i, partial)), "invalid interpolated tail");
            var phase = motion.flightTime(partial);
            motion.bodyPitch(partial);
            motion.bodyRoll(partial);
            motion.bodyLift(partial);
            check(phase == motion.flightTime(partial), "duplicate render mutated the clock");
            check(motion.flightTime(0) <= phase && phase <= motion.flightTime(CURRENT), "partial tick exceeded a snapshot");
        }
        return new Trace(motion, samples);
    }

    private static void groundGaitAndRecovery() {
        var motion = new LindverSecondaryMotion();
        double z = 0;
        for (int tick = 0; tick < 15; tick++)
            motion.samplePosition(tick, FOLDED, false, true, true, false, 1, 0, 0, 0, 0, 0, 0);
        check(motion.gaitPhase(CURRENT) == 0 && Math.abs(motion.wingPitch(0, CURRENT)) < .01,
                "idle has only a small breathing offset");
        double walkPitchRange = 0;
        for (int tick = 15; tick < 55; tick++) {
            z += .18;
            motion.samplePosition(tick, FOLDED, false, true, true, false, 1, 0, 0, z, 0, 0, 0);
            walkPitchRange = Math.max(walkPitchRange, Math.abs(motion.wingPitch(0, CURRENT)));
            check(Math.abs(motion.wingPitch(0, CURRENT)) < .035, "walking looked like a live flap");
        }
        check(walkPitchRange > .009, "walking stayed on the static folded pose");
        for (int tick = 55; tick < 85; tick++) {
            z += .36;
            double lastPhase = motion.gaitPhase(CURRENT);
            motion.samplePosition(tick, FOLDED, false, true, true, false, 1, 0, 0, z, 0, 0, 0);
            double increment = (motion.gaitPhase(CURRENT) - lastPhase + 1) % 1;
            check(increment >= .089 && increment <= .101, "the walk/run handoff reset the authored stride");
        }
        check(motion.wingYaw(0, 1, CURRENT) < -.025 && motion.wingYaw(0, -1, CURRENT) > .025,
                "running wings did not tuck in mirror symmetry");
        float runningYaw = motion.wingYaw(0, 1, CURRENT);
        double gait = motion.gaitPhase(CURRENT);
        motion.samplePosition(85, FOLDED, false, true, true, false, 1, 0, 0, z, 0, 0, 0);
        check(motion.gaitPhase(CURRENT) == gait && Math.abs(motion.wingYaw(0, 1, CURRENT) - runningYaw) < .025,
                "a stop advanced the feet or snapped the wing");
        for (int tick = 86; tick < 120; tick++) {
            motion.samplePosition(tick, FOLDED, false, true, true, false, 1, 0, 0, z, 0, 0, 0);
            double droop = 0;
            for (int i = 0; i < 11; i++) droop += Math.max(0, motion.tailPitch(i, CURRENT));
            check(droop <= Math.toRadians(4.501), "grounded tail exceeded its downward pose allowance");
        }
        check(Math.abs(motion.wingYaw(0, 1, CURRENT)) < .002, "wing failed to settle after stopping");
        double phase = motion.flightTime(CURRENT);
        motion.samplePosition(120, FOLDED, false, true, true, true, 1, 10, 35, z + 100, 175, 0, 0);
        check(motion.gaitPhase(CURRENT) == gait && motion.flightTime(CURRENT) > phase
                && Math.abs(motion.wingRoll(0, 1, CURRENT)) < .015,
                "a ground teleport advanced the stride, reset the flight clock or banked the wing");
    }

    private static void tailMomentumAndCombatBlend() {
        var motion = new LindverSecondaryMotion();
        var reference = new LindverSecondaryMotion();
        double heading = 0;
        for (int tick = 0; tick < 16; tick++) {
            if (tick > 3 && tick < 11) heading += 14;
            if (tick >= 11) heading -= 19;
            hover(motion, tick, false, false, heading);
            if (tick == 11)
                check(motion.tailYaw(10, CURRENT) < 0, "tip reversed immediately with the head");
        }
        check(motion.tailYaw(0, CURRENT) > 0 && motion.tailYaw(10, CURRENT) < motion.tailYaw(0, CURRENT),
                "after reversal the tail did not recover from root to tip");
        boolean overshot = false;
        float drift = motion.tailYaw(0, CURRENT);
        for (int tick = 16; tick < 85; tick++) {
            hover(motion, tick, false, false, heading);
            overshot |= drift * motion.tailYaw(0, CURRENT) < -1e-7;
        }
        check(overshot && Math.abs(motion.tailYaw(0, CURRENT)) < .002, "tail did not overshoot and settle");

        for (int tick = 0; tick < 55; tick++) {
            double yaw = tick * 5;
            motion.samplePosition(tick, HOVER, false, false, tick < 17, false, 1, 0, 0, 0, yaw, 0, 0);
            reference.samplePosition(tick, HOVER, false, false, true, false, 1, 0, 0, 0, yaw, 0, 0);
            if (tick == 17 || tick == 54) {
                double ratio = motion.tailYaw(0, CURRENT) / reference.tailYaw(0, CURRENT);
                check(tick == 17 ? ratio > .68 && ratio < .99 : Math.abs(ratio - .37) < .004,
                        "combat tail weight did not blend between procedural and authored poses");
            }
        }
    }

    public static void main(String[] args) {
        var trace = run(30);
        var low = trace.motion;
        for (int fps : new int[]{60, 144}) {
            var compared = run(fps);
            var other = compared.motion;
            check(Arrays.equals(trace.samples, compared.samples), "mid-flight pose differs at " + fps + " FPS");
            check(low.flightTime(CURRENT) == other.flightTime(CURRENT), "phase depends on FPS");
            for (int i = 0; i < 11; i++) {
                check(low.tailYaw(i, .63F) == other.tailYaw(i, .63F), "turn inertia depends on FPS");
                check(low.tailPitch(i, .63F) == other.tailPitch(i, .63F), "pitch inertia depends on FPS");
            }
        }
        var m = new LindverSecondaryMotion();
        hover(m, 0, false, false, 179);
        hover(m, 1, false, false, -179);
        for (int i = 0; i < 11; i++) check(Math.abs(m.tailYaw(i, CURRENT)) < .12, "yaw wrap causes tail whip");
        float initial = m.tailYaw(5, CURRENT);
        hover(m, 1, false, false, 90);
        check(initial == m.tailYaw(5, CURRENT), "duplicate tick advanced motion");
        double beforeJump = m.flightTime(CURRENT);
        hover(m, 2, false, true, 90);
        check(m.flightTime(CURRENT) > beforeJump, "teleport restarted phase");
        for (int i = 0; i < 11; i++) check(Float.isFinite(m.tailYaw(i, CURRENT)), "teleport created invalid pose");
        hover(m, -1, false, false, 0);
        check(Float.isFinite(m.tailPitch(10, CURRENT)), "timeline reset unsafe");
        for (int i = 0; i < 200; i++) hover(m, i, true, false, 0);
        check(Math.abs(m.tailYaw(7, CURRENT)) < 1e-6 && Math.abs(m.tailPitch(7, CURRENT)) < 1e-6,
                "hidden/dead tail did not settle");
        var other = new LindverSecondaryMotion();
        hover(other, 0, false, false, 0);
        check(Math.abs(other.tailPitch(7, CURRENT)) > .001, "another entity inherited hidden tail");
        hover(m, Double.NaN, false, false, 0);
        hover(m, 0, false, false, 0);
        check(Float.isFinite(m.tailYaw(0, CURRENT)), "invalid input recovery");
        var turning = new LindverSecondaryMotion();
        var straight = new LindverSecondaryMotion();
        hover(turning, 0, false, false, 0);
        hover(straight, 0, false, false, 0);
        hover(turning, 1, false, false, 12);
        hover(straight, 1, false, false, 0);
        float baseLag = Math.abs(turning.tailYaw(0, CURRENT) - straight.tailYaw(0, CURRENT));
        float tipLag = Math.abs(turning.tailYaw(10, CURRENT) - straight.tailYaw(10, CURRENT));
        check(baseLag > tipLag && tipLag > 0, "tip failed to lag the base");
        check(Math.abs(turning.wingRoll(0, 1, CURRENT) + turning.wingRoll(0, -1, CURRENT)) > .01
                && straight.wingRoll(0, 1, CURRENT) == -straight.wingRoll(0, -1, CURRENT),
                "only a turn should break wing symmetry");
        check(straight.bodyRoll(CURRENT) == 0 && turning.bodyRoll(CURRENT) != 0, "body failed to bank");
        var landing = new LindverSecondaryMotion();
        var ground = new LindverSecondaryMotion();
        for (int i = 0; i < 100; i++) {
            landing.updateTick(i, i >= 10 && i <= 16 ? LAND : FOLDED, false, false, 0, 0, 0, 0, 0);
            ground.updateTick(i, FOLDED, false, false, 0, 0, 0, 0, 0);
            if (i == 16) check(landing.wingPitch(0, CURRENT) - ground.wingPitch(0, CURRENT) > .06, "landing did not flare");
        }
        check(Math.abs(landing.wingPitch(0, CURRENT) - ground.wingPitch(0, CURRENT)) < 1e-6, "landing failed to settle");
        var loaded = new LindverSecondaryMotion();
        for (int i = 0; i < 65; i++) loaded.updateTick(i, DIVE, false, false, i % 2 == 0 ? .2 : 1, -.6, i * 19, 0, 0);
        double yaw = 0, pitch = 0;
        for (int i = 0; i < 11; i++) {
            yaw += Math.abs(loaded.tailYaw(i, CURRENT));
            pitch += Math.abs(loaded.tailPitch(i, CURRENT));
        }
        check(yaw < Math.toRadians(31) && pitch < Math.toRadians(24), "accumulated tail angle exceeds its budget");
        groundGaitAndRecovery();
        tailMomentumAndCombatBlend();
        System.out.println("PASS: ground gait, flight sequence, 30/60/144 FPS, phase, tail springs, reversal, combat blend, landing and isolation.");
    }
}
