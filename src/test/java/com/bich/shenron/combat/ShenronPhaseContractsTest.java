package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalClock;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShenronPhaseContractsTest {
    @Test
    void bossbarNamesContainOnlyTheCurrentFighter() {
        for (int phase = 1; phase <= 5; phase++)
            assertEquals(phase == 4 ? "Lindver" : "Shenron",
                    com.bich.shenron.client.event.ShenronPhaseHudLabels.title(phase, false));
        assertEquals("Shenron", com.bich.shenron.client.event.ShenronPhaseHudLabels.title(5, true));
    }
    @Test
    void eachPhaseRetainsItsIntendedMaximumHealth() {
        assertEquals(1000.0F, ShenronBossEntity.PHASE_ONE_MAX_HEALTH);
        assertEquals(1200.0F, ShenronBossEntity.PHASE_TWO_MAX_HEALTH);
        assertEquals(2400.0F, ShenronBossEntity.PHASE_THREE_MAX_HEALTH);
        assertEquals(3600.0F, ShenronBossEntity.PHASE_FOUR_MAX_HEALTH);
        assertEquals(6400.0F, ShenronBossEntity.PHASE_FIVE_MAX_HEALTH);
    }

    @Test
    void phaseFourRequiresExactLinkedLindverDeath() {
        UUID linked = UUID.randomUUID();
        assertEquals(LindverPhaseFourRules.BodyAction.LOAD,
                LindverPhaseFourRules.resolve(true, false));
        assertFalse(LindverPhaseFourRules.canAdvance(true, linked, UUID.randomUUID(), true));
        assertFalse(LindverPhaseFourRules.canAdvance(true, linked, linked, false));
        assertTrue(LindverPhaseFourRules.canAdvance(true, linked, linked, true));
    }

    @Test
    void phaseFiveSkillsRetainSelectionWeights() {
        assertEquals(80, ShenronPhase5Rules.skillWeight("GIANT_SWORD"));
        assertEquals(700, ShenronPhase5Rules.skillWeight("TEMPORAL_DOMINION"));
        assertEquals(880, ShenronPhase5Rules.skillWeight("LINDVER_SHADOW"));
        assertEquals(500, ShenronPhase5Rules.skillWeight("ABSOLUTE_COMMAND"));
        assertEquals(367, ShenronPhase5Rules.skillWeight("REALITY_INVERSION"));
        assertEquals(0, ShenronPhase5Rules.skillWeight("UNKNOWN_SKILL"));
    }

    @Test
    void awakeningAndTemporalSkillUseWorldTickDurations() {
        assertEquals(400, ShenronPhase5Rules.DURATION);
        assertEquals(32.0D, ShenronPhase5Rules.WAVE_RADIUS);
        assertEquals(240, TemporalClock.DURATION);
        assertTrue(TemporalClock.active(120, 360));
        assertFalse(TemporalClock.active(360, 360));
    }

    @Test
    void finalRageHealsLinearlyForFortyFiveSecondsAndEndsAtFullHealth() {
        assertEquals(900, RealityRules.RAGE_TICKS);
        assertEquals(1.0F, RealityRules.rageHealth(6400.0F, 0.0D));
        assertEquals(6400F/45, RealityRules.rageHealth(6400.0F, 20.0D), .001F);
        assertEquals(3200.0F, RealityRules.rageHealth(6400.0F, 450.0D));
        assertEquals(6400.0F, RealityRules.rageHealth(6400.0F, 900.0D));
        assertEquals(6400.0F, RealityRules.rageHealth(6400.0F, 999.0D));
        assertEquals(1.0F, RealityRules.rageHealth(6400.0F, -20.0D));
    }

    @Test
    void etherAndHealthUseSeparateCaps() {
        assertEquals(100.0F, ShenronDamageRules.capIncomingDamage(1000000.0F));
        assertEquals(640.0F, ShenronShieldSystem.calculateShieldDamage(1000000.0F, 6400.0F, 0.10F));
        assertEquals(0.0F, ShenronDamageRules.capIncomingDamage(Float.NaN));
        assertEquals(0.0F, ShenronDamageRules.capIncomingDamage(-1.0F));
        assertEquals(20, ShenronDamageRules.HP_LOCK_TICKS);
        assertEquals(240, ShenronShieldSystem.REGEN_DELAY_TICKS);
    }
}
