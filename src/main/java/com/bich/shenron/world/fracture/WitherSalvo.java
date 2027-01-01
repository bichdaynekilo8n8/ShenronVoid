package com.bich.shenron.world.fracture;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** One score for a complete cast, including impacts that arrive after its animation. */
final class WitherSalvo {
    final long id;
    final GuardianAttack skill;
    final int phase;
    private final Set<UUID> victims = new HashSet<>();
    private int launched, pending, hits, reflected;
    private double directDamage, splashDamage;
    private boolean sealed, reported, interrupted;
    private UUID first, healer;

    WitherSalvo(long id, GuardianAttack skill, int phase) {
        this.id = id;
        this.skill = skill;
        this.phase = phase;
    }

    final class Shot {
        private final Set<UUID> damaged = new HashSet<>();
        private boolean settled, returned;

        long castId() { return WitherSalvo.this.id; }

        boolean reflect() {
            if (settled || returned) return false;
            returned = true;
            reflected++;
            return true;
        }

        boolean applied(UUID victim, float loss, boolean direct) {
            if (settled || returned || !Float.isFinite(loss) || loss <= 0 || !damaged.add(victim)) return false;
            if (damaged.size() == 1) hits++;
            if (first == null) first = victim;
            victims.add(victim);
            if (direct) directDamage += loss;
            else splashDamage += loss;
            return true;
        }

        boolean stoppedHealing(UUID victim) {
            if (settled || !damaged.contains(victim)) return false;
            healer = victim;
            return true;
        }

        WitherSalvo settle() {
            if (!settled) {
                settled = true;
                pending--;
            }
            return WitherSalvo.this;
        }
    }

    Shot launch() {
        if (sealed) throw new IllegalStateException("Closed Wither volley");
        launched++;
        pending++;
        return new Shot();
    }

    void seal(boolean canceled) {
        sealed = true;
        interrupted = canceled;
    }

    boolean takeResult() {
        if (reported || !sealed || pending != 0 || launched == 0) return false;
        reported = true;
        return !interrupted || hits > 0 || reflected > 0;
    }

    boolean successful() { return hits > 0; }
    UUID victim() { return healer != null ? healer : first; }
    boolean interruptedHeal() { return healer != null; }
    double hitRatio() { return (double) hits / Math.max(1, launched); }

    double quality() {
        if (!successful()) return reflected == 0 ? -.55 : -1;
        double score = .12 + .45 * hitRatio() + .25 * Math.min(1, (directDamage + .85 * splashDamage) / 40)
                + .09 * Math.min(2, victims.size() - 1) + (interruptedHeal() ? .18 : 0);
        return Math.clamp(score - .7 * reflected / launched, -1, 1);
    }
}
