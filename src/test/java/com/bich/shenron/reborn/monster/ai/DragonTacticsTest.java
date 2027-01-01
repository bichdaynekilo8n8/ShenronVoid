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
        assertEquals(.68, Config.cooldownScale(3));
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
        combo.executed(VOID_STRAFING_RUN, current, 2, false, 100);
        assertTrue(combo.wants(PLASMA));
        combo.review(110, alternate, 2, false, false, false, 48);
        assertFalse(combo.wants(PLASMA));
        assertEquals(2, ComboPlanner.max(1));
        assertEquals(3, ComboPlanner.max(2));
        assertEquals(4, ComboPlanner.max(3));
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
}
