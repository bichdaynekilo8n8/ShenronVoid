package com.bich.shenron.combat;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 4 policy tests (world/client integration still needs a NeoForge run). */
class LindverStageFourRegressionTest {
    @Test
    void eachOfFourteenAiChannelsIsReachableAndCooldownGated() {
        int[] weights = new int[14];
        for (int skill = 0; skill < 14; skill++) {
            weights[skill] = LindverSkillSelectionRules.eligibleWeight(100, 1, true);
            assertEquals(skill, LindverSkillSelectionRules.choose(skill * 100, weights));
        }
        assertEquals(1400, LindverSkillSelectionRules.totalWeight(weights));
        assertEquals(-1, LindverSkillSelectionRules.choose(1400, weights));
        assertEquals(-1, LindverSkillSelectionRules.choose(-1, weights));
        assertEquals(0, LindverSkillSelectionRules.eligibleWeight(100, 1, false));
        assertEquals(0, LindverSkillSelectionRules.eligibleWeight(100, 0, true));
        for (int skill = 0; skill < 14; skill++) {
            int prior = weights[skill];
            weights[skill] = 0;
            for (int roll = 0; roll < LindverSkillSelectionRules.totalWeight(weights); roll++)
                assertNotEquals(skill, LindverSkillSelectionRules.choose(roll, weights));
            weights[skill] = prior;
        }
    }

    @Test
    void ragePaysFirstConfirmedHitOnlyOncePerCast() {
        assertFalse(LindverPassiveRules.firstHitOfCast(0, 0));
        assertTrue(LindverPassiveRules.firstHitOfCast(1, 0));
        assertFalse(LindverPassiveRules.firstHitOfCast(1, 1));
        assertTrue(LindverPassiveRules.firstHitOfCast(2, 1));
        assertEquals(0, LindverPassiveRules.missingHealthPercent(3000, 3000));
        assertEquals(25, LindverPassiveRules.missingHealthPercent(2250, 3000));
        assertEquals(99, LindverPassiveRules.missingHealthPercent(0.01F, 3000));
        assertEquals(0, LindverPassiveRules.missingHealthPercent(Float.NaN, 3000));
    }

    @Test
    void markIsCasterScopedExpiresAndCannotDoubleApplyInOneTick() {
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        assertEquals(1, LindverPassiveRules.nextMark(0, 0, 0, null, first, 400));
        assertEquals(2, LindverPassiveRules.nextMark(1, 600, 400, first, first, 401));
        assertEquals(-1, LindverPassiveRules.nextMark(2, 601, 401, first, first, 401));
        assertEquals(1, LindverPassiveRules.nextMark(2, 601, 401, first, second, 401));
        assertEquals(1, LindverPassiveRules.nextMark(5, 600, 401, first, first, 600));
        assertEquals(7, LindverPassiveRules.nextMark(6, 900, 700, first, first, 701));
        assertEquals(-1, LindverPassiveRules.nextMark(0, 702, 701, first, first, 701));
        assertEquals(90.0D, LindverPassiveRules.burstDamage(1000, 500), 0.00001D);
        assertEquals(0, LindverPassiveRules.burstDamage(Double.NaN, 200), 0.0D);
    }

    @Test
    void persistedDiscardIsNeverADeathReceipt() throws ReflectiveOperationException {
        UUID owner = UUID.randomUUID(), lindver = UUID.randomUUID();
        PhaseFourEncounterData encounters = new PhaseFourEncounterData();
        encounters.recordDiscard(lindver, owner);
        assertTrue(encounters.hasBeenDiscarded(lindver, owner));
        assertFalse(encounters.hasDied(lindver, owner));
        assertFalse(LindverPhaseFourRules.canAdvance(true, lindver, lindver,
                encounters.hasDied(lindver, owner)));
        assertEquals(LindverPhaseFourRules.BodyAction.LOAD,
                LindverPhaseFourRules.resolve(true, false));
        CompoundTag saved = encounters.save(new CompoundTag(), null);
        assertEquals(1, saved.getList("Discards", 10).size());
        var loader = PhaseFourEncounterData.class.getDeclaredMethod(
                "load", CompoundTag.class, HolderLookup.Provider.class);
        loader.setAccessible(true);
        PhaseFourEncounterData loaded = (PhaseFourEncounterData) loader.invoke(null, saved, null);
        assertTrue(loaded.hasBeenDiscarded(lindver, owner));
        assertFalse(loaded.hasDied(lindver, owner));
        encounters.recordDeath(lindver, owner);
        assertTrue(LindverPhaseFourRules.canAdvance(true, lindver, lindver,
                encounters.hasDied(lindver, owner)));
        assertFalse(LindverPhaseFourRules.canAdvance(false, lindver, lindver, true));
    }
}
