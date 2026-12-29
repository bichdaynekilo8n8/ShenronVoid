package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.BetterEnderDragon;
import com.bich.shenron.reborn.BEDConfig;

final class Debug {
    private long reportAt;
    private long nanos, peak;
    private int ticks;
    private String reason = "observing";

    void reason(String message) {
        if (BEDConfig.INTELLIGENCE.debug()) reason = message;
    }

    void sample(long start, long now, State state, Perception.Contact c, UtilityAI utility,
                ComboPlanner combo, FlightController flight) {
        if (start == 0) return;
        long elapsed = System.nanoTime() - start;
        nanos += elapsed;
        peak = Math.max(peak, elapsed);
        ticks++;
        if (now < reportAt) return;
        BetterEnderDragon.LOGGER.info("[Eternity] state={} target={} threat={} scores={} combo={} flight={} reason={} meanUs={} maxUs={}",
                state, c == null ? "-" : c.id, c == null ? 0 : Math.round(c.threat),
                utility.scores, combo.step, flight.status(), reason, nanos / (1000L*ticks), peak / 1000);
        reportAt = now + 20;
        ticks = 0;
        nanos = peak = 0;
    }
}
