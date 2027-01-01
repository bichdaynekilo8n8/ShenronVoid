package com.bich.shenron.world.fracture;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.bich.shenron.world.fracture.GuardianAttack.*;
import static org.junit.jupiter.api.Assertions.*;

class ReincarnatedWitherTest {
    @Test void healthThresholdsAndArmorDoNotReplayTransitions() {
        assertEquals(1, ReincarnatedCombat.phase(.701F, 1));
        assertEquals(2, ReincarnatedCombat.phase(.70F, 1));
        assertEquals(2, ReincarnatedCombat.phase(.351F, 2));
        assertEquals(3, ReincarnatedCombat.phase(.35F, 1));
        assertEquals(3, ReincarnatedCombat.phase(.85F, 3));
        assertTrue(WitherPhaseProfile.powered(.50F, false));
        assertFalse(WitherPhaseProfile.powered(.501F, false));
        assertTrue(WitherPhaseProfile.powered(.52F, true));
        assertFalse(WitherPhaseProfile.powered(.53F, true));
    }

    @Test void capIsPerLivingRosterAndBatchHasTimeForPoorServerLoad() {
        int[] expected = {10, 20, 30};
        int[] count = new int[WitherLegionRules.ROLES.length];
        for (int phase = 1; phase <= 3; phase++) {
            assertEquals(expected[phase - 1], WitherLegionRules.cap(phase));
            assertEquals(10, WitherLegionRules.missing(phase, count));
            int released = 0;
            for (int tick = 0; tick < POSSESSION.execution; tick += 9)
                released += WitherLegionRules.batchSize(phase, true, Math.max(0, expected[phase - 1] - released));
            assertEquals(expected[phase - 1], released);
            for (var role : WitherLegionRules.ROLES) count[role.ordinal()] = WitherLegionRules.quota(role, phase);
            assertEquals(0, WitherLegionRules.missing(phase, count));
        }
        count[WitherLegionRules.Role.POSSESSED_PHANTOM.ordinal()] -= 2;
        assertEquals(2, WitherLegionRules.missing(3, count));
        assertEquals(0, WitherLegionRules.missing(2, count));
    }

    @Test void fourteenSkillsHaveTimelinesAndTelegraphReleaseDoesNotSlipWithBatches() {
        assertEquals(14, Arrays.stream(WitherTactics.SKILLS).distinct().count());
        for (int phase = 1; phase <= 3; phase++) {
            for (var attack : WitherTactics.SKILLS) {
                var profile = WitherPhaseProfile.of(phase);
                var cast = new WitherCast(attack, profile, 90, profile.windup(attack, false),
                        Math.max(1, (int)Math.round(attack.cooldown * profile.cooldownScale())));
                assertTrue(cast.commit() <= cast.windup());
                assertTrue(cast.duration() > cast.windup(), attack.name());
                assertTrue(cast.cooldown() > 0);
                var state = new GuardianAppearance.Combat(attack, phase, 90, Vec3.ZERO, Vec3.ZERO, 0, 164, cast.windup());
                assertEquals(cast.windup(), state.witherCast().windup());
                assertEquals(cast.duration(), state.witherCast().duration());
                assertEquals(attack.windup, cast.animation(cast.windup()));
            }
        }
        assertFalse(APOCALYPSE.abyssalTechnique());
        assertTrue(HEART_OF_THE_ABYSS.abyssalTechnique());
        assertEquals(2, WitherTechniques.MAX_APOCALYPSES);
        assertTrue(WitherTactics.utility(PHANTOM_RUSH, 2, 14, true, false, false, true, false, false)
                > WitherTactics.utility(PHANTOM_RUSH, 2, 14, false, false, false, false, false, false));
        assertEquals(-1000, WitherTactics.utility(APOCALYPSE, 2, 20, false, true, false, false, false, true));
    }

    @Test void successfulComboBranchesAndInterruptedCastsDoNotGrantFollowups() {
        var combo = new WitherTactics.Combo();
        combo.start(1, POSSESSION, 10);
        combo.finish(1, POSSESSION, WitherTactics.Pattern.DIRECT, 4, 70, 200);
        assertEquals(IDLE, combo.planned(71));
        combo.result(1, POSSESSION, true, false, 70);
        assertEquals(NECROTIC_COMMAND, combo.planned(71));
        combo.start(2, NECROTIC_COMMAND, 80);
        combo.result(2, NECROTIC_COMMAND, true, false, 111);
        combo.finish(2, NECROTIC_COMMAND, WitherTactics.Pattern.DIRECT, 4, 123, 200);
        assertEquals(BARRAGE, combo.planned(124));
        combo.reset();
        combo.start(3, SOUL_REAPER, 160);
        combo.finish(3, SOUL_REAPER, WitherTactics.Pattern.DIRECT, 4, 208, 200);
        combo.result(3, SOUL_REAPER, false, false, 208);
        assertEquals(IDLE, combo.planned(209));
    }

    @Test void leechSharesOneSlidingCapAcrossHitsAndSurvivesSerialization() {
        var budget = new WitherLegionRules.HealingBudget();
        assertEquals(6F, budget.use(100, 2200, 6), 1e-5);
        assertEquals(5F, budget.use(101, 2200, 30), 1e-5);
        assertEquals(0F, budget.use(119, 2200, 10), 1e-5);
        var saved = new CompoundTag();
        budget.save(saved);
        var loaded = new WitherLegionRules.HealingBudget();
        loaded.load(saved);
        assertEquals(6F, loaded.use(120, 2200, 10), 1e-5);
        assertEquals(5F, loaded.use(121, 2200, 10), 1e-5);
        assertEquals(0F, loaded.use(121, 2200, Float.NaN), 1e-5);
        assertEquals(70.4F, WitherLegionRules.reaperHeal(2200, 8), .001);
        assertEquals(35.2F, WitherLegionRules.reaperHeal(2200, 2), .001);
    }
}
