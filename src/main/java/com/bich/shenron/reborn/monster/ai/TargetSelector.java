package com.bich.shenron.reborn.monster.ai;

import java.util.UUID;

/** Streaming comparison avoids sorting players. A lost lock is released immediately. */
final class TargetSelector {
    private UUID locked, best, other;
    private long since;
    private double current, highest, alternate;
    void resetScores() {
        current = highest = alternate = Double.NEGATIVE_INFINITY;
        best = other = null;
    }
    void offer(UUID id, double score) {
        if (id.equals(locked)) current = score;
        else if (score > alternate) { alternate = score; other = id; }
        if (score > highest) { highest = score; best = id; }
    }
    UUID choose(long now) {
        UUID next = best;
        if (current != Double.NEGATIVE_INFINITY) {
            if (now - since >= 200 && other != null && alternate >= current - 16) next = other;
            else if (now - since < 36 || highest < current + 8) next = locked;
        }
        if (next == null || !next.equals(locked)) since = now;
        return locked = next;
    }
}
