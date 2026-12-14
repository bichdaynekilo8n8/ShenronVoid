package com.bich.shenron.combat;

/** Cosmetic-only flight decisions. No damage, navigation, gravity or skill clocks are changed. */
public final class LindverWingFlightRules {
    public enum Mode {
        FOLDED, TAKEOFF, CLIMB, HOVER, CRUISE, DIVE, BRAKE, LAND, GLIDE;
        private static final Mode[] ALL = values();
        public boolean airborne() { return this != FOLDED && this != LAND; }
        public static Mode fromId(int id) {
            return id >= 0 && id < ALL.length ? ALL[id] : FOLDED;
        }
    }
    public record Sample(boolean supported, boolean powered, boolean liftIntent,
                         boolean diveIntent, boolean landingIntent, boolean disabled,
                         boolean hidden, boolean teleported, double vertical, double horizontal) { }
    // Four controller blend ticks plus the authored five-tick takeoff / four-tick fold.
    public static final int POSE_BLEND_TICKS = 4;
    public static final int TAKEOFF_TICKS = 9, LAND_TICKS = 8;
    private LindverWingFlightRules() { }

    /** Server-only ephemeral history, recreated on join/load; never copied to NBT. */
    public static final class Tracker {
        private long lastTick = Long.MIN_VALUE;
        private Mode mode = Mode.FOLDED;
        private int airborneTicks, groundedTicks, pendingTicks;
        private int brakeTicks;
        private double lastHorizontal;
        private Mode pendingMode = Mode.FOLDED;
        public Mode mode() { return mode; }
        public void reset() {
            lastTick = Long.MIN_VALUE; mode = Mode.FOLDED;
            airborneTicks = groundedTicks = pendingTicks = 0;
            brakeTicks = 0;
            lastHorizontal = 0;
            pendingMode = Mode.FOLDED;
        }
        public Mode update(long now, Sample sample) {
            if (lastTick == now) return mode;
            if (now < lastTick) { reset(); lastTick = now; return mode; }
            int delta = lastTick == Long.MIN_VALUE ? 1 : (int) Math.min(8, now - lastTick);
            lastTick = now;
            if (sample.hidden || !Double.isFinite(sample.vertical)
                    || !Double.isFinite(sample.horizontal)) {
                mode = Mode.FOLDED; airborneTicks = groundedTicks = pendingTicks = 0;
                brakeTicks = 0;
                lastHorizontal = 0;
                pendingMode = Mode.FOLDED; return mode;
            }
            double dy = sample.teleported ? 0 : sample.vertical;
            double horizontal = sample.teleported ? 0 : Math.max(0, sample.horizontal);
            if (!sample.teleported && (mode == Mode.CRUISE || mode == Mode.GLIDE) && lastHorizontal > .26
                    && horizontal < lastHorizontal * .59 && dy > -.095) brakeTicks = 5;
            else brakeTicks = Math.max(0, brakeTicks - delta);
            if (sample.teleported) brakeTicks = 0;
            lastHorizontal = horizontal;
            boolean powered = sample.powered && !sample.disabled;
            boolean lifting = powered && sample.liftIntent && !sample.teleported && dy >= -0.01;
            if (sample.supported && !lifting) {
                groundedTicks = Math.min(LAND_TICKS + 3, groundedTicks + delta);
                // One collision sample is often a stair lip or stale landing contact.
                if (mode.airborne() && groundedTicks < 2) return mode;
                pendingTicks = 0;
                airborneTicks = 0;
                brakeTicks = 0;
                mode = mode.airborne() || (mode == Mode.LAND && groundedTicks <= LAND_TICKS + 1)
                        ? Mode.LAND : Mode.FOLDED;
                return mode;
            }
            groundedTicks = 0;
            airborneTicks = Math.min(100, airborneTicks + delta);
            if (!powered) {
                // A step over a stair gap is not a powered takeoff. A real fall opens a glide.
                if (airborneTicks >= 3 || mode.airborne()) mode = Mode.GLIDE;
                else mode = Mode.FOLDED;
                return mode;
            }
            Mode wanted;
            if (sample.landingIntent) wanted = Mode.BRAKE;
            else if (sample.diveIntent || dy < (mode == Mode.DIVE ? -0.035 : -0.10)) wanted = Mode.DIVE;
            else if (airborneTicks <= TAKEOFF_TICKS) wanted = Mode.TAKEOFF;
            else if (brakeTicks > 0) wanted = Mode.BRAKE;
            else if (dy > (mode == Mode.CLIMB ? 0.012 : 0.035)) wanted = Mode.CLIMB;
            else if (!sample.liftIntent && horizontal > (mode == Mode.GLIDE ? .38 : .58)
                    && Math.abs(dy) < (mode == Mode.GLIDE ? .04 : .025)) wanted = Mode.GLIDE;
            else if (horizontal > (mode == Mode.CRUISE ? 0.035 : 0.065)) wanted = Mode.CRUISE;
            else wanted = Mode.HOVER;
            // Urgent dive/braking and the first powered stroke remain immediate.
            if (wanted == mode || wanted == Mode.DIVE || wanted == Mode.BRAKE
                    || wanted == Mode.TAKEOFF || mode == Mode.TAKEOFF || !mode.airborne()) {
                mode = wanted; pendingTicks = 0; pendingMode = wanted;
            } else {
                if (pendingMode != wanted) { pendingMode = wanted; pendingTicks = 0; }
                pendingTicks += delta;
                if (pendingTicks >= 3) { mode = wanted; pendingTicks = 0; }
            }
            return mode;
        }
    }

    /** A full-speed dash can approach four blocks per tick; a blink must not look like acceleration. */
    public static boolean discontinuous(double dx, double dy, double dz, double ticks) {
        return ticks != 1 || dx * dx + dy * dy + dz * dz > 36;
    }

    /** Pose intent comes from the already-synchronized skill pose, not from client NBT. */
    public static boolean liftIntent(int midPose, int latePose) {
        return midPose == LindverMidSkillRules.STORM_RISE
                || midPose == LindverMidSkillRules.DIVE_FLIGHT
                || midPose == LindverMidSkillRules.CLAW_POUNCE
                || latePose == LindverLateSkillRules.BARRAGE_RISE;
    }
    public static boolean diveIntent(int midPose, int latePose) {
        return midPose == LindverMidSkillRules.DIVE_STRIKE
                || latePose == LindverLateSkillRules.BARRAGE_DIVE;
    }
    public static boolean landingIntent(int midPose, int latePose) {
        return midPose == LindverMidSkillRules.DIVE_LAND
                || midPose == LindverMidSkillRules.CLAW_LAND
                || latePose == LindverLateSkillRules.BARRAGE_LAND
                || latePose == LindverLateSkillRules.AERIAL_LAND;
    }
}
