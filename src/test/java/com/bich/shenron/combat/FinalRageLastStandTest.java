package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FinalRageLastStandTest {
    @Test void ultimatesTakePriorityAndLateWindupsCannotWasteTheFinalSeconds() {
        assertTrue(RealityRules.ragePower("CELESTIAL_ANNIHILATION")>RealityRules.ragePower("ABSOLUTE_ANNIHILATION"));
        assertTrue(RealityRules.ragePower("ABSOLUTE_ANNIHILATION")>RealityRules.ragePower("INHERITED_SLASH"));
        assertTrue(RealityRules.rageWindow(640,240,1,20));
        assertFalse(RealityRules.rageWindow(641,240,1,20));
        assertTrue(RealityRules.rageWindow(780,240,3,40));
        assertFalse(RealityRules.rageWindow(781,240,3,40));
        assertTrue(RealityRules.rageWindow(890,22,3,2));
        assertFalse(RealityRules.rageWindow(891,22,3,2));
        assertEquals(3,RealityRules.ragePlayback("ABSOLUTE_ANNIHILATION"));
        assertEquals(1,RealityRules.ragePlayback("CELESTIAL_ANNIHILATION"),"world timeline must stay synchronized");
    }
    @Test void allThreeUltimateTimelinesFitWithTheirFullTails() {
        assertTrue(RealityRules.rageLindverWindow(0));
        assertFalse(RealityRules.rageLindverWindow(RealityRules.RAGE_CELESTIAL_EARLIEST - LindverUltimateLaserRules.TOTAL_TICKS));
        assertTrue(RealityRules.rageAbsoluteWindow(RealityRules.RAGE_ABSOLUTE_START, 240));
        assertFalse(RealityRules.rageAbsoluteWindow(177, 240));
        assertTrue(RealityRules.rageAbsoluteWindow(220, 60));
        assertTrue(RealityRules.rageWindow(RealityRules.RAGE_CELESTIAL_LATEST, CelestialRules.END, 1, 2));
        assertFalse(RealityRules.rageWindow(RealityRules.RAGE_CELESTIAL_LATEST + 1, CelestialRules.END, 1, 2));
    }
    @Test void oldAndNewSavesKeepTheirRecoveryProgressWithoutRestartingRage() {
        assertEquals(450,RealityRules.restoreRageTicks(200,0));
        assertEquals(450,RealityRules.restoreRageTicks(200,400));
        assertEquals(450,RealityRules.restoreRageTicks(450,900));
        assertEquals(900,RealityRules.restoreRageTicks(900,900));
        assertEquals(0,RealityRules.restoreRageTicks(-20,400));
        assertEquals(900,RealityRules.restoreRageTicks(Integer.MAX_VALUE,400));
    }
}
