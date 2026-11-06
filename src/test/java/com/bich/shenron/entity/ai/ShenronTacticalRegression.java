package com.bich.shenron.entity.ai;

import java.util.UUID;

/** Runs via LegacyRegressionSuitesTest or directly with Java 21; no Minecraft bootstrap needed. */
public final class ShenronTacticalRegression {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    private static ShenronTacticalRules.Situation situation(double distance, double height,
            boolean sight, boolean moving, double health, double shield, ShenronCombatMemory.Profile p) {
        return new ShenronTacticalRules.Situation(distance,
                Math.sqrt(Math.max(0, distance * distance - height * height)), height, sight,
                health, shield, false, moving, height > 2.5, p);
    }
    private static boolean chain(int phase, int cast, boolean same, boolean ready, boolean valid,
                                  boolean interrupted, boolean landed, boolean spatial, long now) {
        return ShenronTacticalRules.canChain(phase, cast, same, ready, valid,
                interrupted, landed, spatial, now, 100);
    }
    public static void main(String[] args) {
        checks = 0;
        check(ShenronTacticalRules.enabled(0), "Phase 1 internal ID is zero");
        check(!ShenronTacticalRules.enabled(1), "Awakening ID is not a combat phase");
        check(ShenronTacticalRules.enabled(2) && ShenronTacticalRules.enabled(3), "Phase 2/3 enabled");
        check(ShenronTacticalRules.desiredGroundRange(0, 1, ShenronCombatMemory.Profile.EMPTY) == 3.35,
                "Phase 1 ground spacing uses internal ID");
        var memory = new ShenronCombatMemory();
        UUID a = new UUID(1, 1), b = new UUID(2, 2);
        for (int i = 0; i < 100; i += 5) memory.observe(a, i, true, true, true);
        var learned = memory.profile(a, 100);
        check(learned.blocking() > .8 && learned.ranged() > .8 && learned.airborne() > .8,
                "sustained observations must be learned");
        check(memory.profile(b, 100).equals(ShenronCombatMemory.Profile.EMPTY), "target isolation");
        memory.observe(a, 100, false, false, false);
        var once = memory.profile(a, 100);
        for (int i = 0; i < 20; i++) memory.observe(a, 100, true, true, true);
        check(memory.profile(a, 100).equals(once), "duplicate substeps cannot amplify learning");
        for (int i = 105; i < 300; i += 5) memory.observe(a, i, false, false, false);
        check(memory.profile(a, 300).blocking() < .05, "old habits must decay");
        memory.incomingRanged(b, 300); memory.incomingRanged(b, 301);
        check(memory.profile(b, 301).ranged() >= .5, "projectile evidence works without a held bow");

        memory.beginMelee(a, 300, false); memory.resolveMelee(a, 310, true);
        check(memory.profile(a, 310).dodges() == 0, "out-of-range windup is not a dodge");
        for (int i = 0; i < 3; i++) {
            memory.beginMelee(a, 320 + i * 20, true);
            memory.resolveMelee(a, 330 + i * 20, true);
        }
        check(memory.profile(a, 371).dodges() == 3, "consecutive escapes are remembered");
        memory.resolveMelee(a, 372, true);
        check(memory.profile(a, 372).dodges() == 3, "impact must be counted only once");
        memory.beginMelee(a, 380, true); memory.resolveMelee(a, 390, false);
        check(memory.profile(a, 390).dodges() == 0, "hit or blocked impact breaks dodge streak");
        memory.beginMelee(a, 400, true); memory.cancelMelee(); memory.resolveMelee(a, 410, true);
        check(memory.profile(a, 410).dodges() == 0, "interruption cannot count as a dodge");
        memory.beginMelee(a, 420, true); memory.resolveMelee(a, 451, true);
        check(memory.profile(a, 451).dodges() == 0, "stale windup cannot count as a dodge");
        memory.beginMelee(a, 460, true); memory.resolveMelee(a, 470, true);
        check(memory.profile(a, 711).dodges() == 0, "dodge streak times out independently");
        memory.resolveTelegraph(a, 720, true);
        check(memory.profile(a, 720).dodges() == 1, "new evasion cannot revive an expired streak");
        memory.resolveTelegraph(a, 721, true);
        check(memory.profile(a, 721).dodges() >= 2, "escaping real laser warnings teaches ranged evasion");
        check(memory.profile(b, 721).dodges() == 0, "warning outcomes remain per target");
        memory.resolveTelegraph(a, 722, false);
        check(memory.profile(a, 722).dodges() == 0, "staying in a real warning breaks the evade streak");
        for (int i = 0; i < 50; i++) memory.resolveTelegraph(a, 730 + i, true);
        check(memory.profile(a, 780).dodges() == 6, "evasion streak is capped");
        memory.expire(1380);
        check(memory.size() == 0, "inactive entries expire");
        for (int i = 0; i < 100; i++) memory.observe(new UUID(0, i), 1000, true, false, false);
        check(memory.size() == ShenronCombatMemory.CAPACITY, "hard capacity bound");
        check(memory.profile(new UUID(0, 0), 1000).equals(ShenronCombatMemory.Profile.EMPTY), "LRU eviction");
        memory.clear(); check(memory.size() == 0, "encounter reset");
        memory.observe(a, 1000, true, true, true); memory.expire(0);
        check(memory.size() == 0, "clock rollback clears stale observations");

        var empty = ShenronCombatMemory.Profile.EMPTY;
        var close = situation(4, 0, true, false, 1, 1, empty);
        var far = situation(28, 0, true, false, 1, 1, empty);
        var above = situation(10, 8, true, false, 1, 1, empty);
        var hidden = situation(5, 0, false, false, 1, 1, empty);
        check(ShenronTacticalRules.suitable("AREA_CURSE", close), "curse within actual radius");
        check(!ShenronTacticalRules.suitable("AREA_CURSE", far), "curse must not be wasted at 28 blocks");
        check(ShenronTacticalRules.suitable("ABYSS_NOVA", close), "close Nova");
        check(!ShenronTacticalRules.suitable("ABYSS_NOVA", above), "Nova cannot reach a high flyer");
        check(!ShenronTacticalRules.suitable("VOID_GRASP", situation(11, 0, true, false, 1, 1, empty)),
                "Grasp selection must respect its seven-block pull");
        check(!ShenronTacticalRules.suitable("THROAT_GRAB", hidden), "no catching through walls");
        check(!ShenronTacticalRules.suitable("GIANT_SWORD", hidden), "no blind heavy cast");
        check(!ShenronTacticalRules.suitable("BLACK_HOLE", hidden), "no hidden combo target");
        check(!ShenronTacticalRules.suitable("RADIAL_SLASH", above), "horizontal slash vertical reach");
        check(!ShenronTacticalRules.suitable("ABYSS_NOVA", situation(Double.NaN, 0, true, false, 1, 1, empty)),
                "invalid target coordinates");
        var evasive = situation(5, 0, true, true, 1, 1, new ShenronCombatMemory.Profile(3, 0, 0, 0));
        check(ShenronTacticalRules.utility("VOID_GRASP", evasive) > ShenronTacticalRules.utility("VOID_GRASP", close),
                "adapt to repeated dodges");
        check(ShenronTacticalRules.utility("GIANT_SWORD", evasive) < ShenronTacticalRules.utility("GIANT_SWORD", close),
                "avoid a long commitment against repeated dodges");
        var archer = situation(20, 0, true, false, 1, 1, new ShenronCombatMemory.Profile(0, 0, .9, 0));
        check(ShenronTacticalRules.utility("REFLECT_SHIELD", archer) > ShenronTacticalRules.utility("REFLECT_SHIELD", close),
                "reflect against ranged pressure");
        check(ShenronTacticalRules.utility("INHERITED_HEAL", situation(5, 0, true, false, .2, .1, empty))
                > ShenronTacticalRules.utility("INHERITED_HEAL", close), "urgent heal");
        check(ShenronTacticalRules.desiredGroundRange(2, .1, empty)
                > ShenronTacticalRules.desiredGroundRange(2, 1, empty), "create space without shield");
        check(ShenronTacticalRules.desiredGroundRange(2, 1, archer.learned())
                < ShenronTacticalRules.desiredGroundRange(2, 1, empty), "close on archers");

        check(chain(3, 3, true, true, true, false, true, true, 100), "valid finisher at expiry boundary");
        check(!chain(3, 3, true, false, true, false, true, true, 80), "finisher cooldown rechecked");
        check(!chain(3, 3, false, true, true, false, true, true, 80), "cannot transfer combo to another target");
        check(!chain(3, 3, true, true, false, false, true, true, 80), "stun/death/awakening cancels combo");
        check(!chain(3, 3, true, true, true, true, true, true, 80), "heavy counter interrupts combo");
        check(!chain(3, 3, true, true, true, false, false, true, 80), "missed setup cannot chain");
        check(!chain(3, 3, true, true, true, false, true, false, 80), "escape cancels combo");
        check(!chain(3, 3, true, true, true, false, true, true, 101), "combo deadline");
        check(!chain(3, 2, true, true, true, false, true, true, 80), "phase change cancels combo");
        check(!chain(5, 3, true, true, true, false, true, true, 80), "Phase 5 never enters tactical chaining");
        check(!ShenronTacticalRules.enabled(4) && !ShenronTacticalRules.enabled(5), "Phase 4/5 scope isolation");
        System.out.println("ShenronTacticalRegression: " + checks + " checks passed");
    }
}
