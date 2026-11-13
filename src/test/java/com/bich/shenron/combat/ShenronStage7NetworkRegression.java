package com.bich.shenron.combat;

/** Headless, deterministic network coalescing and packet ordering checks. */
public final class ShenronStage7NetworkRegression {
    private static int checks;
    private ShenronStage7NetworkRegression() { }

    public static void main(String[] args) {
        check(ShenronStage7SyncRules.fieldUpdate(100, -1, 0), "first field snapshot");
        check(!ShenronStage7SyncRules.fieldUpdate(139, 100, 0), "no idle broadcast per tick");
        check(ShenronStage7SyncRules.fieldUpdate(140, 100, 0), "40-tick heartbeat");
        check(ShenronStage7SyncRules.fieldUpdate(103, 100, 4), "two-block movement sync");
        check(!ShenronStage7SyncRules.fieldUpdate(103, 100, 3.99), "subthreshold movement");
        check(ShenronStage7SyncRules.fieldUpdate(80, 100, 0), "world tick reset");

        check(ShenronStage7SyncRules.acceptFieldStart(10, 10, 150, -1, -1), "initial cast");
        check(!ShenronStage7SyncRules.acceptFieldStart(160, 10, 150, -1, -1), "expired packet");
        check(!ShenronStage7SyncRules.acceptFieldStart(30, 10, 150, -1, 10), "late start after stop");
        check(!ShenronStage7SyncRules.acceptFieldStart(31, 10, 150, 20, -1), "older cast cannot replace new");
        check(ShenronStage7SyncRules.acceptFieldStart(40, 40, 180, 20, 10), "new cast after old stop");
        check(!ShenronStage7SyncRules.acceptFieldStart(40, -1, 180, -1, -1), "malformed negative start");

        check(ShenronStage7SyncRules.lindverHudUpdate(100, -1, 0, 0, 0, 0, 0, 0), "first HUD");
        check(!ShenronStage7SyncRules.lindverHudUpdate(101, 100, 100, 100, 1, 100, 100, 1), "unchanged HUD");
        check(ShenronStage7SyncRules.lindverHudUpdate(101, 100, 100, 100, 1, 100, 100, 2), "laser phase immediate");
        check(ShenronStage7SyncRules.lindverHudUpdate(101, 100, 10, 100, 1, 0, 100, 1), "shield break immediate");
        check(!ShenronStage7SyncRules.lindverHudUpdate(103, 100, 100, 100, 1, 99, 100, 1), "small delta coalesced");
        check(ShenronStage7SyncRules.lindverHudUpdate(105, 100, 100, 100, 1, 99, 100, 1), "five tick armor delta");
        check(ShenronStage7SyncRules.lindverHudUpdate(140, 100, 100, 100, 1, 100, 100, 1), "HUD heartbeat");

        long lastField=0, lastHud=0;
        int fieldPackets=1, hudPackets=1;
        for (long now=1; now<140; now++) {
            if (ShenronStage7SyncRules.fieldUpdate(now,lastField,0)) {
                fieldPackets++;lastField=now;
            }
            if (ShenronStage7SyncRules.lindverHudUpdate(now,lastHud,100,100,1,100,100,1)) {
                hudPackets++;lastHud=now;
            }
        }
        check(fieldPackets == 4 && hudPackets == 4, "bounded idle traffic for 140 world ticks");
        check(fieldPackets < 14 && hudPackets < 28, "coalescing compared to previous periodic sends");
        System.out.println("ShenronStage7NetworkRegression: PASS (" + checks
                + " checks, synthetic 140 ticks: field=" + fieldPackets + ", HUD=" + hudPackets + ")");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
