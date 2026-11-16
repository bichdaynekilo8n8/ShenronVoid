package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShenronCinematicPresentationTest {
    @Test void samplesAuthoritativeWorkWithBoundedPartialInterpolation() {
        for(int duration:new int[]{140,200,400})for(int elapsed=0;elapsed<duration;elapsed++) {
            assertEquals(Math.min(duration,elapsed+.5F),ShenronCinematicPresentation.sample(
                    elapsed,duration,100,100,.5F,true,false));
            assertEquals(Math.min(duration,elapsed+2.5F),ShenronCinematicPresentation.sample(
                    elapsed,duration,100,110,.5F,true,false));
        }
        assertEquals(100.5F,ShenronCinematicPresentation.sample(100,140,100,1000,.5F,true,true));
        assertEquals(100.5F,ShenronCinematicPresentation.sample(100,200,100,1000,.5F,false,false));
        assertEquals(100F,ShenronCinematicPresentation.sample(100,200,Long.MIN_VALUE,1000,Float.NaN,true,false));
        assertEquals(0,ShenronCinematicPresentation.sample(400,0,100,1000,.5F,true,false));
    }
    @Test void repeatedOrRegressingPacketsDoNotDuplicateSouls() {
        int emitted=-1,count=0;
        for(int tick:new int[]{31,32,32,33,36,32,36,37,40,40,56,144,400}) {
            int interval=ShenronCinematicPresentation.soulInterval(tick,emitted);
            if(interval>=0){assertTrue(interval>emitted);emitted=interval;count++;}
        }
        assertEquals(4,count);
        assertEquals(132,ShenronCinematicPresentation.soulInterval(135,-1),"late join emits only current interval");
        assertEquals(-1,ShenronCinematicPresentation.soulInterval(100,132));
    }
}
