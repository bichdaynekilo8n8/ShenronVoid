package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SovereignRebirthPresentationTest {
    @Test void existingSovereignRegressionStillPasses() {ShenronSovereignRegression.main(new String[0]);}
    @Test void glintsFollowExactlyTheElevenAuthoredArmorLocks() {
        String[] bones={"right_greave","left_greave","waist","chest","back","right_gauntlet","left_gauntlet","right_pauldron","left_pauldron","crown","crest"};
        for(int i=0;i<bones.length;i++){
            String bone="void_armor_"+bones[i];int lock=178+4*i;
            assertEquals(0,ShenronCinematicPresentation.armorGlint(bone,lock-.01F));
            assertEquals(1,ShenronCinematicPresentation.armorGlint(bone,lock));
            assertEquals(.5F,ShenronCinematicPresentation.armorGlint(bone,lock+2),1e-6);
            assertEquals(0,ShenronCinematicPresentation.armorGlint(bone,lock+4));
        }
        assertEquals(0,ShenronCinematicPresentation.armorGlint("head",190));
    }
    @Test void heartbeatAccentsFollowExistingCorePulsePeaks() {
        for(int i=0;i<3;i++) {
            int accent=ShenronPhase5Ritual.heartbeatTick(i);
            float peak=100;
            for(float t=100+i*26;t<126+i*26;t+=.01F)
                if(ShenronPhase5Rules.corePulse(t)>ShenronPhase5Rules.corePulse(peak))peak=t;
            assertTrue(Math.abs(accent-peak)<1,"accent / peak "+accent+" / "+peak);
            assertTrue(Math.abs(ShenronPhase5Ritual.heartbeatCueTick(i)+1.7F-peak)<.5F,"measured OGG accent follows core");
        }
    }
    @Test void legacyLoadCommitsPastCuesWithoutReplayingFutureOnes() {
        int[] cues={1,60,105,131,157,178,182,186,190,194,198,202,206,210,214,218,220,300,380};
        for(int t=0;t<=400;t++) {
            int expected=0;
            for(int bit=0;bit<cues.length;bit++)if(cues[bit]<=t)expected|=1<<bit;
            assertEquals(expected,ShenronPhase5Ritual.committedMask(t),"elapsed "+t);
        }
    }
    @Test void coreAndHaloMeetCombatValuesAtHandoff() {
        assertEquals(1,ShenronCinematicPresentation.sovereignCoreScale(400),1e-6);
        assertEquals(.45F,ShenronCinematicPresentation.sovereignRingPulse(400),1e-6);
        assertEquals(1,ShenronCinematicPresentation.sovereignCoreScale(399.99F),1e-5);
        assertEquals(.45F,ShenronCinematicPresentation.sovereignRingPulse(399.99F),1e-5);
        for(float t=0;t<=400;t+=.25F){
            assertTrue(Float.isFinite(ShenronCinematicPresentation.sovereignCoreScale(t)));
            assertTrue(ShenronCinematicPresentation.sovereignCoreScale(t)>0);
        }
    }
    @Test void environmentHasBoundedContinuousDistanceFade() {
        assertEquals(1,ShenronCinematicPresentation.environmentDistance(0));
        assertEquals(1,ShenronCinematicPresentation.environmentDistance(40));
        assertEquals(.5,ShenronCinematicPresentation.environmentDistance(44),1e-6);
        assertEquals(0,ShenronCinematicPresentation.environmentDistance(48));
        assertEquals(0,ShenronCinematicPresentation.environmentDistance(96));
    }
}
