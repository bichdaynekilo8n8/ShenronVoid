package com.bich.shenron.reborn.monster.ai;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static com.bich.shenron.reborn.monster.ai.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class DragonTacticsTest {
    private static SkillScorer.Context context(int phase, double distance, boolean bed) {
        return new SkillScorer.Context(phase, distance, 12, .9, .8, true,
                false, false, true, true, true, true, true, false, false, false,
                3, .7, bed, false, 1, 1);
    }

    @Test
    void actionGatesAndPhaseTuning() {
        assertEquals(19, Action.values().length);
        assertEquals(8, Arrays.stream(Action.values()).filter(Action::maneuver).count());
        for (Action action : Action.values()) {
            assertSame(action, Action.byKey(action.key));
            if (!action.maneuver()) continue;
            assertTrue(action.impact < action.duration, action.key);
            assertTrue(action.cooldown * 20 > action.duration, action.key);
            for (int phase = 1; phase <= 3; phase++) {
                assertEquals(phase >= action.minPhase, SkillScorer.legal(action, context(phase, 48, false)), action.key);
                assertFalse(SkillScorer.legal(action, context(phase, 86, false)), action.key);
            }
        }
        assertEquals(1.15, Config.patrolSpeed(1));
        assertEquals(1.40, Config.patrolSpeed(2));
        assertEquals(1.65, Config.patrolSpeed(3));
        assertEquals(2.65, Config.diveSpeed(3));
        assertEquals(.25, Config.cooldownScale(3));
    }

    @Test
    void visibleBedFavorsFeintAndPreventsUnavoidableDive() {
        var scene = context(2, 48, true);
        var profile = new CombatMemory.Profile();
        double withoutHistory = SkillScorer.score(PREDATORS_FEINT, scene, profile, 100, false, 0);
        profile.dodge = .85;
        profile.blast = .72;
        assertTrue(SkillScorer.legal(PREDATORS_FEINT, scene));
        assertFalse(SkillScorer.legal(ECLIPSE_DIVE, scene));
        assertTrue(SkillScorer.score(PREDATORS_FEINT, scene, profile, 100, false, 0) > withoutHistory);
        profile.vx = 8;
        assertTrue(MovementPredictor.lead(profile, Vec3.ZERO, 160, 9, 1).length() <= 17);
        assertEquals(Vec3.ZERO, MovementPredictor.lead(profile, Vec3.ZERO, 0, 9, 1));
    }

    @Test
    void targetLockHysteresisAndComboCancellation() {
        var selector = new TargetSelector();
        UUID current = UUID.randomUUID(), alternate = UUID.randomUUID();
        selector.resetScores();
        selector.offer(current, 50);
        assertEquals(current, selector.choose(10));
        selector.resetScores();
        selector.offer(current, 50);
        selector.offer(alternate, 55);
        assertEquals(current, selector.choose(61));
        selector.resetScores();
        selector.offer(alternate, 55);
        assertEquals(alternate, selector.choose(62));

        var combo = new ComboPlanner();
        combo.executed(VOID_STRAFING_RUN, current, 2, 100);
        assertTrue(combo.wants(PLASMA));
        combo.review(110, alternate, 2, false, false, 48);
        assertFalse(combo.wants(PLASMA));
        assertEquals(3, ComboPlanner.max(1));
        assertEquals(4, ComboPlanner.max(2));
        assertEquals(6, ComboPlanner.max(3));
    }

    @Test
    void hazardReservationAndHitWindowPreventChains() {
        var coordinator = new HazardCoordinator();
        UUID player = UUID.randomUUID();
        var center = new Vec3(10, 60, 10);
        assertTrue(coordinator.reserveArea(center, 14, 100, 200));
        assertFalse(coordinator.reserveArea(center, 12, 110, 180));
        assertTrue(coordinator.areaFree(center, 3, 99));
        assertFalse(coordinator.areaFree(center.add(16, 0, 0), 3, 120));
        assertTrue(coordinator.areaFree(center.add(18, 0, 0), 3, 120));
        coordinator.reserve(player, RAIN, 130);
        assertFalse(coordinator.open(player, ECLIPSE_DIVE, 139));
        assertTrue(coordinator.claim(player, ECLIPSE_DIVE, 153));
        assertFalse(coordinator.claim(player, RAPT, 165));
        assertTrue(coordinator.claim(player, FIREBALL, 169));
        coordinator.clear();
        assertTrue(coordinator.areaFree(center, 6, 135));
    }

    @Test void predatorClockRebasesOnceAndSeparatesAnimationFromCooldown() {
        var clocks = new java.util.HashMap<String, Long>();
        assertEquals(6, State.interval(1));
        assertEquals(3, State.interval(2));
        assertEquals(2, State.interval(3));
        UtilityAI.phaseChanged(clocks, 1, 100);
        clocks.put(PLASMA.key, 300L);
        UtilityAI.phaseChanged(clocks, 2, 100);
        assertEquals(210L, clocks.get(PLASMA.key));
        UtilityAI.phaseChanged(clocks, 2, 100);
        assertEquals(210L, clocks.get(PLASMA.key));
        assertEquals(102, UtilityAI.recovery(clocks, ECLIPSE_DIVE, 100, 1, false, 3));
        assertFalse(clocks.containsKey(ECLIPSE_DIVE.lane.name()));
        assertEquals(114, UtilityAI.recovery(clocks, ECLIPSE_DIVE, 110, 1, true, 3));
        assertTrue(UtilityAI.ready(clocks, FIREBALL, 114, false));
        assertFalse(UtilityAI.ready(clocks, ECLIPSE_DIVE, 114, false));
        assertTrue(UtilityAI.ready(clocks, ECLIPSE_DIVE, 114, true));
        clocks.put(ECLIPSE_DIVE.key, 128L);
        assertFalse(UtilityAI.ready(clocks, ECLIPSE_DIVE, 114, true));
    }

    @Test void supportAndRushCombosAdaptToTargetLoss() {
        var combo = new ComboPlanner();
        var id = UUID.randomUUID();
        combo.executed(RAIN, id, 3, 100);
        assertTrue(combo.awaitingOrb(id, 101));
        combo.executed(ORB, id, 3, 106);
        assertTrue(combo.wants(LASER));
        combo.executed(LASER, id, 3, 140);
        assertTrue(combo.wants(ECLIPSE_DIVE));
        combo.executed(ECLIPSE_DIVE, id, 3, 165);
        assertTrue(combo.wants(GALE));
        combo.review(166, UUID.randomUUID(), 3, false, false, 22);
        assertFalse(combo.wants(GALE));
        combo.executed(FIREBALL, id, 3, 180);
        assertTrue(combo.wants(BITE));
        combo.executed(BITE, id, 3, 220);
        assertTrue(combo.wants(BUFFET));
        combo.executed(BUFFET, id, 3, 244);
        assertTrue(combo.wants(SWEEP));
    }
}
