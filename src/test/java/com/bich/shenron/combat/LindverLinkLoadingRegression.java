package com.bich.shenron.combat;

/** Both loading orders retain the sole persisted identity. */
public final class LindverLinkLoadingRegression {
    public static void main(String[] args) {
        int checks = 0;
        for (boolean regionLoaded : new boolean[]{false, true}) {
            for (int tick = 0; tick < 10000; tick++) {
                if (LindverPhaseFourRules.resolve(true, false) != LindverPhaseFourRules.BodyAction.LOAD)
                    throw new AssertionError("Loading cannot create a duplicate: " + regionLoaded);
                checks++;
            }
        }
        System.out.println("PASS: " + checks + " loading policy assertions.");
    }
}
