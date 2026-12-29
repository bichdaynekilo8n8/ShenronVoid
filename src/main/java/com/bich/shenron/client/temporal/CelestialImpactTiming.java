package com.bich.shenron.client.temporal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Real-time envelope: tick rate and frame count never control the cinematic duration. */
public final class CelestialImpactTiming {
    public static final double HOLD_MS = 160, FADE_MS = 220, TOTAL_MS = HOLD_MS + FADE_MS;
    private record Cast(UUID owner, long start) { }
    private final Map<Cast, Long> received = new HashMap<>();

    public boolean accept(UUID owner, long start, long impactTick, long worldTick) {
        prune(worldTick);
        // Permit normal client clock skew; discard stale occurrences after reconnect/lag.
        if (worldTick - impactTick > 20 || impactTick - worldTick > 20) return false;
        return received.putIfAbsent(new Cast(owner, start), impactTick) == null;
    }

    public void clear() { received.clear(); }

    public void prune(long worldTick) {
        received.values().removeIf(tick -> worldTick - tick > 40);
    }

    public static float envelope(double milliseconds) {
        if (milliseconds < 0 || milliseconds >= TOTAL_MS) return 0;
        if (milliseconds <= HOLD_MS) return 1;
        double t = (milliseconds - HOLD_MS) / FADE_MS;
        return (float) (1 - t * t * (3 - 2 * t));
    }
}
