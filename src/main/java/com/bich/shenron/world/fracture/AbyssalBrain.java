package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.fracture.abyssal.WRConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import static com.bich.shenron.world.fracture.AbyssalCombat.*;

/** Per-encounter decision state. The executor owns cast frames, recovery and damage. */
final class AbyssalBrain {
    final AbyssalSenses senses;
    private final Warden boss;
    private final AbyssalMovement movement;
    private final AbyssalTactics tactics;
    private AbyssalProfile focus, locked;
    private AbyssalTactics.Plan plan;
    private long holdUntil, decideAt, targetAt, senseAt, squadAt, debugAt;
    long recoveryStart = -1000;
    private boolean continued, executed, lost;
    private int nearby, ranged;
    private long crowdAt;
    private long serial, epoch, credited, lastDecision = Long.MIN_VALUE;
    private final AbyssalOutcome.Controls controls;
    private int phase;
    private long nanos, samples;
    private double initialMspt = -1;
    private AbyssalOutcome outcome;
    private final AbyssalOutcome[] pending = new AbyssalOutcome[16];
    private int count;

    AbyssalBrain(Warden boss, AbyssalOutcome.Controls controls) {
        this.boss = boss;
        this.controls = controls;
        senses = new AbyssalSenses(boss);
        tactics = new AbyssalTactics(boss, controls);
        movement = new AbyssalMovement(boss);
    }

    Player tick(long now, int phase, int state, boolean recovery, List<Entity> children, Player current) {
        if (this.phase != phase) resetChain();
        this.phase = phase;
        var timing = AbyssalTiming.phase(phase);
        if (now >= senseAt) {
            senses.scent(now);
            senseAt = next(now, 10);
        }
        boolean alert = senses.consumeAlert(now);
        if (alert) {
            targetAt = now;
            decideAt = now;
        }
        if (state == NONE && (now >= targetAt || current != null && !senses.valid(current))) {
            targetAt = now + timing.decisionTicks();
            var chosen = senses.select(focus, now, holdUntil);
            if (chosen != focus) {
                resetChain();
                movement.changed();
                focus = chosen;
                holdUntil = now + timing.targetHold();
                decideAt = now;
                if (focus != null) GuardianAppearance.detected(boss);
            }
            current = senses.resolve(focus);
        }
        if (focus != null && !focus.fresh(now)) {
            if (!lost) resetChain();
            lost = true;
        } else lost = false;
        poll(now);
        if (state == NONE && (now >= crowdAt || alert)) {
            crowdAt = now + timing.decisionTicks();
            nearby = ranged = 0;
            for (var p : senses.memory.values()) {
                if (!p.fresh(now) || senses.resolve(p) == null) continue;
                double distance = p.last.distanceToSqr(boss.position());
                if (distance <= 49) nearby++;
                if (distance <= 24 * 24) ranged++;
            }
        }
        if (now >= squadAt && !children.isEmpty()) {
            AbyssalSquad.orders(boss, children, senses, focus, now, phase);
            squadAt = next(now, 15);
        }
        if (state != NONE) movement.state = AbyssalMovement.State.ATTACK;
        else {
            movement.navigate(focus, distracted(now) ? senses.diversion : null, phase, now, recovery, nearby >= 2);
        }
        return current;
    }

    private long next(long now, int interval) {
        int offset = Math.floorMod(boss.getId() - now, interval);
        return now + interval + Math.min(offset, 20 - interval);
    }

    private boolean distracted(long now) {
        return senses.diversion != null && now < senses.diversionUntil
                && (focus == null || now - focus.heard > 15 && now - focus.attacked > 50);
    }

    int choose(long now, long[] until, int totems) {
        if (now < decideAt || lastDecision == now || tactics.combo.resting(now)) return NONE;
        lastDecision = now;
        decideAt = now + AbyssalTiming.phase(phase).decisionTicks();
        if (focus == null || distracted(now) || senses.resolve(focus) == null) return NONE;
        int overlap = 0;
        for (int i = 0; i < count; i++) {
            var receipt = pending[i];
            if (receipt.profile != focus) continue;
            overlap |= 1 << receipt.skill;
            if (receipt.skill == SPIKES || receipt.skill == GRASP) overlap |= (1 << SPIKES) | (1 << GRASP);
        }
        plan = tactics.choose(focus, phase, now, until, totems, nearby, ranged, overlap);
        return plan == null ? NONE : plan.skill();
    }

    void begin(int skill, long now) {
        movement.stop();
        if (skill == LEAP_LAND || skill == EMERGE_ATTACK) return;
        if (skill == PHASE_ROAR || skill == STAGGER) { resetChain(); return; }
        locked = focus;
        if (locked == null && skill == HEART) {
            locked = new AbyssalProfile(boss.getUUID(), now);
            locked.last = boss.position();
        }
        if (locked == null) return;
        if (plan == null || plan.skill() != skill) {
            var point = tactics.aim(locked, skill, phase, now, 0);
            plan = new AbyssalTactics.Plan(skill, point, skill == LEAP || skill == BURROW
                    ? AbyssalTerrain.destination(boss, point, skill == LEAP) : null, 0, false);
        }
        continued = tactics.combo.bonus(skill, locked.id, phase, now) > 0;
        int depth = continued ? tactics.combo.depth() + 1 : 1;
        tactics.combo.interrupt();
        tactics.started(skill);
        executed = false;
        outcome = new AbyssalOutcome(locked, skill, phase, depth, ++serial, epoch, controls);
    }

    Vec3 aim(int skill, long now, int elapsed) {
        if (locked == null) return boss.position().add(boss.getLookAngle().scale(5));
        if (plan != null && (elapsed == 0 || skill == LEAP || skill == BURROW)) return plan.aim();
        if (!locked.fresh(now)) return locked.last;
        return tactics.aim(locked, skill, phase, now, elapsed);
    }

    Vec3 destination() { return plan == null ? null : plan.destination(); }
    boolean tracked(Player p, long now) {
        var profile = senses.memory.get(p.getUUID());
        return profile != null && profile.fresh(now) && senses.valid(p);
    }
    Vec3 known(Player p, int skill, long now) {
        var profile = senses.memory.get(p.getUUID());
        if (profile == null || !profile.fresh(now) || !senses.valid(p)) return null;
        var track = AbyssalTiming.timeline(skill, phase);
        return tactics.aim(profile, skill, phase, now, skill == HARVEST ? track.impact() : track.release());
    }
    AbyssalProfile contact(Player player, long now) {
        var p = player == null ? null : senses.memory.get(player.getUUID());
        return p != null && p.fresh(now) && senses.valid(player) ? p : null;
    }

    Vec3 signal(Player player, Vec3 from, long now) {
        var contact = senses.memory.get(player.getUUID());
        if (contact == null || !contact.fresh(now) || contact.obstructed || !senses.valid(player)) return null;
        return contact.forecast(Math.min(15, from.distanceTo(contact.last) / .7), phase, now, WRConfig.prediction.get());
    }

    AbyssalOutcome outcome() { return outcome; }

    void commit(long now, boolean achieved) {
        if (locked == null || plan == null) return;
        if (!executed && plan.counter()) locked.countered = now;
        executed = true;
        if (achieved && outcome != null) outcome.utility(locked.id);
    }

    private void resetChain() { epoch++; tactics.combo.interrupt(); }

    private boolean resolve(AbyssalOutcome receipt, long now, boolean interrupted) {
        if (receipt.resolve(now, interrupted) == AbyssalOutcome.Result.PENDING) return false;
        tactics.finished(receipt, now);
        if (receipt.success() && receipt.primarySuccess() && receipt.epoch == epoch && receipt.phase == phase
                && receipt.profile == focus && focus.fresh(now) && receipt.cast > credited && !distracted(now)) {
            credited = receipt.cast;
            tactics.combo.accept(receipt.skill, focus.id, phase, now, receipt.chain);
        }
        return true;
    }

    private void poll(long now) {
        for (int i = count - 1; i >= 0; --i) {
            if (!resolve(pending[i], now, false)) continue;
            pending[i] = pending[--count];
            pending[count] = null;
        }
    }

    void finish(long now, boolean interrupted) {
        if (outcome != null && !resolve(outcome, now, interrupted)) {
            if (count == pending.length) {
                // Eviction must not train a miss for a projectile that can still connect.
                int oldest = 0;
                for (int i = 1; i < count; i++) if (pending[i].cast < pending[oldest].cast) oldest = i;
                pending[oldest].close();
                pending[oldest] = pending[--count];
            }
            pending[count++] = outcome;
        }
        recoveryStart = now;
        locked = null;
        outcome = null;
        plan = null;
        if (interrupted) resetChain();
    }

    int recovery(long now, int ordinary) {
        var tuning = AbyssalTiming.phase(phase);
        if (tactics.combo.resting(now)) return tuning.fullRecovery();
        if (focus != null && focus.fresh(now) && tactics.combo.open(focus.id, now))
            return Math.min(ordinary, Math.max(4, tuning.recoveryMin() / 2));
        return ordinary;
    }

    void clear() {
        resetChain();
        while (count > 0) {
            pending[--count].close();
            pending[count] = null;
        }
        senses.memory.clear();
    }

    void debug(long now, int skill, long elapsed) {
        nanos += elapsed;
        samples++;
        if (now < debugAt) return;
        debugAt = now + 100;
        double mspt = ((net.minecraft.server.level.ServerLevel) boss.level()).getServer().getAverageTickTimeNanos() / 1e6;
        if (initialMspt < 0) initialMspt = mspt;
        ShenronMod.LOGGER.info("Abyssal {} target={} threat={} style={} pressure={} pathFailures={} skill={} combo={} result={} scores={} mean_us={} server_mspt={} initial_mspt={}",
                movement.state, focus == null ? "-" : focus.id, focus == null ? 0 : focus.threat,
                focus == null ? "-" : focus.style(now), focus == null ? 0 : focus.pressure(now),
                focus == null ? 0 : focus.failures, CLIPS[skill], continued, focus == null ? "-" : focus.reason,
                tactics.trace(), nanos / samples / 1000, mspt, initialMspt);
        samples = nanos = 0;
    }
}
