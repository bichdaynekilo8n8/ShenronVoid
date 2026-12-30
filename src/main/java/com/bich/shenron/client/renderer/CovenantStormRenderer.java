package com.bich.shenron.client.renderer;

import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** Shared sky presentation constants for the altar cinematics. */
final class CovenantStormRenderer {
    static final double DEATH_RIFT_HEIGHT = 20.1;

    private CovenantStormRenderer() { }

    static double darkness(double age) {
        return envelope(age, 70, 229, SILENCE, END) * .89;
    }

}
