package com.bich.shenron.combat;

/** Headless owner-isolation and bounded-hazard regressions. */
public final class ShenronStage7LifecycleRegression {
    private static int checks;
    private ShenronStage7LifecycleRegression() { }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        for (int n = 0; n <= 100; n++) {
            int tornadoSlots = ShenronHazardCapacity.available(n, ShenronHazardCapacity.TORNADOES);
            int holeSlots = ShenronHazardCapacity.available(n, ShenronHazardCapacity.BLACK_HOLES);
            check(tornadoSlots >= 0 && tornadoSlots <= 4, "tornado capacity bounded");
            check(holeSlots >= 0 && holeSlots <= 1, "black hole capacity bounded");
            check(n + tornadoSlots <= Math.max(n, 4), "tornado cap never overfilled");
            check(n + holeSlots <= Math.max(n, 1), "black hole cap never overfilled");
            if (n >= 4) check(tornadoSlots == 0, "no stacked second tornado field");
            if (n >= 1) check(holeSlots == 0, "no stacked black holes");
        }
        // Capacity is computed using each owner's active count; an existing
        // field belonging to boss A cannot lock boss B out of its own slots.
        int bossA = ShenronHazardCapacity.available(4, 4);
        int bossB = ShenronHazardCapacity.available(0, 4);
        check(bossA == 0 && bossB == 4, "independent bosses keep independent slots");
        System.out.println("ShenronStage7LifecycleRegression: PASS (" + checks + " checks)");
    }
}
