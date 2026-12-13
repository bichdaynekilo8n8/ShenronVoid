package com.bich.shenron.combat;

/** Skill 34's server-tick, area and escrow contract; independent of world state. */
public final class AbsoluteCommandRules {
    public static final int COMMAND_COUNT = 10;
    public static final int PREPARATION_TICKS = 60, ENFORCEMENT_TICKS = 100, VERDICT_TICKS = 20;
    public static final int CAST_TICKS = PREPARATION_TICKS + ENFORCEMENT_TICKS + VERDICT_TICKS;
    public static final int PENALTY_TICKS = 600;
    public static final int COOLDOWN_TICKS = 700;
    public static final double HALF_WIDTH = 64.0D;
    static final double HEIGHT_TOLERANCE = .5;
    private AbsoluteCommandRules() { }

    public static boolean inside(double dx, double dz) {
        return Double.isFinite(dx) && Double.isFinite(dz)
                && Math.abs(dx) <= HALF_WIDTH && Math.abs(dz) <= HALF_WIDTH;
    }

    public static float healthEscrow(float maximumHealth, float currentHealth) {
        if (!Float.isFinite(maximumHealth) || !Float.isFinite(currentHealth)
                || maximumHealth <= 0 || currentHealth <= 1) return 0;
        return Math.min(maximumHealth * 0.5F, Math.max(0.0F, currentHealth - 1.0F));
    }

    enum Phase {
        PREPARATION(PREPARATION_TICKS), ENFORCEMENT(ENFORCEMENT_TICKS), VERDICT(VERDICT_TICKS), PUNISHMENT(PENALTY_TICKS);

        private final int duration;
        Phase(int duration) { this.duration = duration; }
        int remaining(long deadline, long now) { return (int) Math.clamp(deadline - now, 0, duration); }
    }

    record Evidence(boolean armed, boolean looking, boolean shielding, boolean moved, boolean flying,
                    boolean consuming, boolean attacked, double height, boolean forced) { }

    /** Per-subject review starts at enforcement. `forced` suspends motion, gaze and stop clocks. */
    static final class Review {
        private int gazeTicks, stoppedTicks;
        private boolean violated;

        boolean violated() { return violated; }

        void latch() { violated = true; }

        void sample(int order, Evidence input) {
            if (violated) return;
            if (input.forced) { gazeTicks = 0; stoppedTicks = 0; }
            violated = switch (order) {
                case 0 -> input.armed;
                case 1 -> !input.forced && (gazeTicks = input.looking ? gazeTicks + 1 : 0) > 3;
                case 2 -> input.shielding;
                case 3 -> !input.forced && input.moved;
                case 4 -> input.flying;
                case 5 -> input.consuming;
                case 6 -> !input.forced && (stoppedTicks = input.moved ? 0 : stoppedTicks + 1) > 15;
                case 7 -> input.attacked;
                case 8 -> !input.forced && input.height < -HEIGHT_TOLERANCE;
                case 9 -> !input.forced && input.height > HEIGHT_TOLERANCE;
                default -> false;
            };
        }
    }
}
