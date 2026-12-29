package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.abyssal.WRConfig;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

import static com.bich.shenron.world.fracture.AbyssalCombat.*;

final class AbyssalTactics {
    static final int[] SKILLS = {SWIPE, SEIZE, SLAM, ROAR, SONIC, SPIKES, LEAP, BURROW, GRASP, ECHO, HARVEST, TOTEMS, BEAM, REND, FISSURE, BARRAGE, ENCLOSURE, CASCADE, HEART};
    record Plan(int skill, Vec3 aim, Vec3 destination, double score, boolean counter) {}
    record Context(int phase, double range, double dy, double pitch, boolean grounded, boolean open,
                   boolean fresh, boolean crowd, int totems, double slamRadius) {}

    static final class Combo {
        private UUID opponent;
        private int previous, depth;
        private long expires, restUntil;
        void interrupt() { previous = depth = 0; opponent = null; }
        boolean open(UUID id, long now) { return id.equals(opponent) && now <= expires && now >= restUntil; }
        boolean resting(long now) { return now < restUntil; }
        int depth() { return depth; }

        int bonus(int skill, UUID id, int phase, long now) {
            if (!open(id, now) || depth >= AbyssalTiming.phase(phase).maxCombo()) return 0;
            if (previous == SWIPE && skill == SLAM || previous == ROAR && skill == SLAM
                    || previous == LEAP && (skill == SWIPE || skill == REND) || previous == SPIKES && skill == SONIC) return 15;
            if (phase < 2) return 0;
            return switch (previous) {
                case ECHO -> skill == BURROW || skill == FISSURE ? 15 : skill == SONIC ? 8 : 0;
                case BURROW -> skill == SLAM ? 15 : skill == SWIPE ? 8 : 0;
                case GRASP -> skill == SPIKES ? 15 : skill == SONIC ? 9 : 0;
                case SPIKES -> skill == LEAP ? 9 : 0;
                case LEAP -> skill == SEIZE ? 15 : 0;
                case SEIZE -> skill == SWIPE ? 15 : 0;
                case TOTEMS -> skill == HARVEST || skill == CASCADE ? 15 : 0;
                case HARVEST -> skill == SPIKES ? 15 : skill == BEAM && phase == 3 ? 14 : 0;
                case ROAR -> skill == LEAP || skill == SONIC ? 11 : 0;
                case SLAM -> skill == REND || skill == GRASP ? 15 : 0;
                case ENCLOSURE -> skill == BARRAGE ? 15 : 0;
                case SONIC -> phase == 3 && skill == LEAP ? 12 : 0;
                default -> 0;
            };
        }
        void complete(int skill, UUID id, int phase, long now, boolean useful, boolean continued) {
            if (!useful) { interrupt(); return; }
            accept(skill, id, phase, now, continued && id.equals(opponent) ? depth + 1 : 1);
        }
        void accept(int skill, UUID id, int phase, long now, int chain) {
            var tuning = AbyssalTiming.phase(phase);
            if (resting(now)) return;
            if (chain >= tuning.maxCombo()) {
                interrupt();
                restUntil = now + tuning.fullRecovery();
                return;
            }
            previous = skill;
            depth = chain;
            opponent = id;
            expires = now + 74;
        }
    }

    final Combo combo = new Combo();
    private final Warden boss;
    private final Plan[] options = new Plan[STATE_COUNT];
    private final long[] terrainRetry = new long[STATE_COUNT];
    private final StringBuilder trace = new StringBuilder();
    private int last, older;
    private final AbyssalOutcome.Controls controls;
    private long lastSwipe = -1000;
    private int blockedSkill;
    private UUID evaluated;

    AbyssalTactics(Warden boss, AbyssalOutcome.Controls controls) {
        this.boss = boss;
        this.controls = controls;
    }

    static String reject(int s, Context c) {
        if (c.phase < CLIPS[s].abyssalMinimumPhase()) return "phase";
        if (!c.fresh && s != ECHO) return "lost";
        if (!c.open && (s == SEIZE || s == SWIPE || s == BEAM || s == HARVEST)) return "cover";
        double r = c.range, h = Math.abs(c.dy);
        boolean valid = switch (s) {
            case SWIPE -> r <= 5.5 && h <= 4;
            case SEIZE -> r <= 4.4 && h <= 2;
            case SLAM -> h <= 2 && (r <= 4.8 || c.grounded && r <= c.slamRadius + 2.6);
            case ROAR -> r <= 7 && (c.crowd || r <= 2);
            case SONIC -> r <= 26;
            case ECHO -> r <= 26;
            case SPIKES -> r <= 18 && (c.phase >= 2 || h <= 2) && c.grounded;
            case LEAP -> r >= 5 && r <= 18 && h <= 7 && c.grounded;
            case BURROW -> r >= 3 && r <= 24 && h <= 7 && c.grounded;
            case GRASP -> r <= 22 && c.grounded;
            case HARVEST -> r <= 24;
            case TOTEMS -> r <= 22 && c.totems < 2;
            case BEAM -> r <= 26 && c.pitch >= -30 && c.pitch <= 40;
            case REND -> r >= 3 && r <= 9 && h <= 2.5 && c.open;
            case FISSURE -> r <= 20 && h <= 3 && c.grounded;
            case BARRAGE -> r <= 26 && h <= 12;
            case ENCLOSURE -> r >= 4 && r <= 22 && h <= 5 && c.grounded;
            case CASCADE -> r <= 24 && c.totems >= 2;
            case HEART -> r <= 24;
            default -> false;
        };
        return valid ? null : "range/pose/resource";
    }

    static boolean enabled(int s) {
        return GuardianCombatConfig.enabled(CLIPS[s]) && switch (s) {
            case ECHO -> WRConfig.enableEcho.get();
            case SPIKES -> WRConfig.enableSpikes.get();
            case SEIZE -> WRConfig.enableSeize.get();
            case BURROW -> WRConfig.enableBurrow.get();
            case GRASP -> WRConfig.enableGrasp.get();
            case LEAP -> WRConfig.enableLeap.get();
            case TOTEMS -> WRConfig.enableTotems.get();
            case HARVEST -> WRConfig.enableHarvest.get();
            case BEAM -> WRConfig.enableBeam.get();
            default -> true;
        };
    }

    static boolean counters(int s, AbyssalProfile p, long now) {
        if (p.pressure(now) <= .2) return false;
        return switch (s) {
            case SONIC, BARRAGE -> p.flying + p.cover + p.pillar + p.shots + p.healing > 1;
            case BEAM, HARVEST -> p.flying + p.running + p.shield + p.shots > 1;
            case BURROW, LEAP -> p.shots + p.running + p.failures + p.cover + p.pillar > 1;
            case GRASP, SPIKES, FISSURE, ENCLOSURE -> p.shield + p.healing + p.camping + p.teleports > 1;
            case ECHO -> p.cover + p.teleports + p.running > 1;
            case TOTEMS, CASCADE -> p.shots + p.camping > 1;
            case REND -> p.dodge + p.running > .4 || p.recent(AbyssalProfile.Signal.DODGE_LEFT,now,24)
                    || p.recent(AbyssalProfile.Signal.DODGE_RIGHT,now,24);
            default -> false;
        };
    }

    static double utility(int s, Context c, AbyssalProfile p, long now) {
        return score(s, c, p, now, 0, c.crowd ? 2 : 1);
    }

    private static int group(int s) {
        return switch (s) {
            case LEAP, BURROW -> 1;
            case SEIZE, GRASP -> 2;
            case SLAM, SPIKES, ROAR, FISSURE, ENCLOSURE -> 3;
            case BEAM, SONIC, BARRAGE -> 4;
            case HARVEST, TOTEMS, CASCADE -> 5;
            default -> 10 + s;
        };
    }

    private static double unit(double v) { return Math.clamp(v, 0, 1); }

    private static double score(int s, Context c, AbyssalProfile p, long now, int combo, int targets) {
        double r = c.range;
        double optimum = switch (s) {
            case SWIPE, SEIZE -> 2.6;
            case SLAM, ROAR -> 4;
            case SPIKES, GRASP, FISSURE, ENCLOSURE -> 9;
            case REND -> 6;
            case LEAP, BURROW -> 13;
            default -> 16;
        };
        double fit = 1 - unit(Math.abs(r - optimum) / (optimum + 3));
        boolean mobile = p.velocity.horizontalDistanceSqr() > .012;
        double trust = mobile ? p.certainty(now) : p.confidence;
        boolean area = group(s) == 3 || s == GRASP || s == BEAM || s == ECHO || s == HARVEST;
        double hit = unit(.33 + .37 * fit + .30 * trust + (area ? .07 : 0)
                - (c.open || s == SONIC || s == ECHO || s == BURROW ? 0 : .19));
        if (s == ECHO) hit = !c.fresh ? .97 : p.obstructed || p.teleports > 1 ? .8 : .22;
        if (s == SWIPE && p.shield > 1) hit *= .45;
        if (s == SONIC && (!c.grounded || !c.open)) hit = Math.max(.84, hit);
        boolean punish = p.recent(AbyssalProfile.Signal.HEAL, now, 22) || p.recent(AbyssalProfile.Signal.COUNTER, now, 12);
        int delay = AbyssalTiming.timeline(s, c.phase).release();
        double counter = switch (s) {
            case SWIPE -> p.melee / 4;
            case SEIZE -> p.shield / 2;
            case SPIKES, GRASP, FISSURE, ENCLOSURE -> (p.camping + p.shield + p.healing + p.pillar) / 3;
            case LEAP, BURROW -> (p.running + p.cover + p.failures + p.ranged + p.shots) / 4;
            case ECHO -> (p.teleports + p.cover) / 3;
            case SLAM, ROAR -> c.crowd ? 1 : p.melee / 5;
            case SONIC, BARRAGE -> (p.shots + p.cover + p.flying + p.pillar + p.healing) / 3;
            case REND -> p.dodge + (p.velocity.horizontalDistance() * 2);
            case BEAM, HARVEST, CASCADE -> (p.shield + p.running + p.flying + c.totems) / 3;
            default -> (p.camping + p.ranged) / 4;
        };
        if (punish && delay <= 16) counter += .55;
        double danger = mobile ? unit(p.velocity.horizontalDistance() * delay / Math.max(2, CLIPS[s].range - r + 2)) : 0;
        double risk = (s == ECHO ? 0 : danger * (1 - .65 * trust) * 15)
                + unit(p.counterTiming) * Math.min(9, delay * .25) + (punish && delay > 22 ? 5 : 0);
        double effectiveness = unit(.5 + p.effectiveness(s, now) * .05);
        double crowd = area ? unit((targets - 1) * .5) : 0;
        return 30 * hit + 20 * fit + 15 * unit(counter) + Math.min(15, combo)
                + 10 * effectiveness + 10 * crowd - risk;
    }

    static double leadTicks(int skill, double range) {
        return leadTicks(skill, range, 1, 0);
    }

    static double leadTicks(int skill, double range, int phase, int elapsed) {
        var t = AbyssalTiming.timeline(skill, phase);
        double impact = switch (skill) {
            case SEIZE -> t.release();
            case SONIC, BARRAGE -> t.release() + range / 1.1;
            case REND -> t.release() + Math.max(0,range - 2) / 1.1;
            case FISSURE -> t.release() + range * 1.6;
            case LEAP -> t.impact();
            case BURROW -> t.release() + Math.ceil(range / (phase == 3 ? .55 : .45))
                    + AbyssalTiming.timeline(EMERGE_ATTACK, phase).impact();
            case SPIKES -> t.release() + 6 + Math.max(0, range - 2) / 1.35;
            case HARVEST -> t.impact() + range / .7;
            case BEAM -> t.release() + 37;
            case SLAM -> t.impact() + Math.max(0, range - 2.6) * 16 / (GuardianCombatConfig.SPEC.isLoaded() ? WRConfig.slamRadius.get() : 9);
            default -> t.impact();
        };
        return Math.max(0, impact - elapsed);
    }

    Vec3 aim(AbyssalProfile p, int s, int phase, long now, int elapsed) {
        double range = boss.position().distanceTo(p.last);
        double delay = leadTicks(s, range, phase, elapsed);
        Vec3 point = p.forecast(delay, phase, now, WRConfig.prediction.get());
        if (point.distanceToSqr(p.last) < .01 || !AbyssalTerrain.clear(boss, p.last.add(0,.6,0), point.add(0,.6,0))) return p.last;
        return point;
    }

    Plan choose(AbyssalProfile p, int phase, long now, long[] until, int totems, int nearby, int ranged, int overlap) {
        trace.setLength(0);
        if (!p.id.equals(evaluated)) {
            evaluated = p.id;
            java.util.Arrays.fill(terrainRetry, 0);
            blockedSkill = NONE;
        }
        Vec3 chest = boss.position().add(0, 2.2, 0);
        Vec3 delta = p.last.subtract(boss.position());
        boolean open = AbyssalTerrain.clear(boss, chest, p.last.add(0, 1.45, 0));
        boolean fresh = p.fresh(now);
        boolean ground = p.grounded || !p.gliding && AbyssalTerrain.floor(boss.level(), p.last, 0, 1) != null;
        var c = new Context(phase, delta.length(), delta.y, -Math.toDegrees(Math.atan2(delta.y - .75, delta.horizontalDistance())),
                ground, open, fresh, nearby >= 2, totems, WRConfig.slamRadius.get());
        double best = -Double.MAX_VALUE;
        int size = 0;
        for (int s : SKILLS) {
            if (s == HEART) continue;
            String reason = now < until[s] ? "cooldown" : !enabled(s) ? "disabled" : reject(s, c);
            if (reason == null && (s == GRASP || s == SEIZE) && controls.immune(p.id, now)) reason = "control";
            if (reason == null && controls.protectedFrom(p.id, -1, now) && s != ECHO && s != TOTEMS) reason = "held";
            if (reason == null && s == SWIPE && now - lastSwipe < 24) reason = "repeat";
            if (reason == null && (s == LEAP || s == BURROW) && (!boss.onGround() || boss.isPassenger())) reason = "air";
            if (reason == null && now < terrainRetry[s]) reason = "terrain-cache";
            if (reason != null) { log(s, reason); continue; }
            Vec3 aim = aim(p, s, phase, now, 0);
            if (aim.distanceTo(boss.position()) > CLIPS[s].range && s != SLAM) aim = p.last;
            Vec3 destination = null;
            boolean safe = true;
            switch (s) {
                case LEAP, BURROW -> {
                    destination = AbyssalTerrain.destination(boss, aim, s == LEAP);
                    safe = destination != null;
                }
                case SPIKES, GRASP, FISSURE -> safe = AbyssalTerrain.floor(boss.level(), aim, 1, 2) != null;
                case SONIC, BARRAGE -> safe = AbyssalTerrain.sonic(boss, chest, aim.add(0, 1.45, 0));
                case BEAM, HARVEST -> safe = AbyssalTerrain.clear(boss, chest, aim.add(0, 1.45, 0));
                case ENCLOSURE -> safe = AbyssalTerrain.enclosure(boss, aim) != null;
                case CASCADE -> safe = totems >= 2;
                case TOTEMS -> safe = AbyssalSquad.site(boss, p.last, 0) != null;
                case SEIZE -> {
                    var hand = boss.position().add(aim.subtract(boss.position()).multiply(1,0,1).normalize().scale(1.9)).add(0,2.2,0);
                    var room = new net.minecraft.world.phys.AABB(hand, hand).inflate(.31, .91, .31);
                    safe = AbyssalTerrain.loaded(boss.level(), room) && boss.level().noCollision(boss, room)
                            && AbyssalTerrain.clear(boss, chest, aim.add(0, 1.2, 0));
                }
                case SLAM -> {
                    var center = boss.position().add(aim.subtract(boss.position()).multiply(1,0,1).normalize().scale(2.6));
                    safe = AbyssalTerrain.loaded(boss.level(), new net.minecraft.world.phys.AABB(center, center).inflate(.6))
                            && (open && c.range <= 4.8 || c.grounded && AbyssalTerrain.floor(boss.level(), center, 1, 2) != null);
                }
            }
            if (!safe) { terrainRetry[s] = now + 20; log(s, "terrain"); continue; }
            int targets = s == SLAM || s == ROAR ? nearby : ranged;
            double score = score(s, c, p, now, combo.bonus(s, p.id, phase, now), targets)
                    - (s == last ? 23 : s == older ? 7 : group(s) == group(last) ? 6 : 0)
                    - (blockedSkill == s ? 6 : 0) - Math.min(18, p.missStreak(s, now) * 8)
                    - ((overlap & (1 << s)) != 0 ? 12 : 0);
            if (WRConfig.debugAI.get()) log(s, Long.toString(Math.round(score)));
            options[size++] = new Plan(s, aim, destination, score, counters(s, p, now));
            best = Math.max(best, score);
        }
        if (size == 0) return null;
        // A repeated miss is a hard exclusion only when a credible alternative exists.
        double alternative = -Double.MAX_VALUE;
        for (int i = 0; i < size; i++) if (p.missStreak(options[i].skill, now) < 2)
            alternative = Math.max(alternative, options[i].score);
        boolean change = alternative >= 24;
        if (change) best = alternative;
        double window = 9 - phase * 2;
        double total = 0;
        for (int i = 0; i < size; i++) {
            var option = options[i];
            if (change && p.missStreak(option.skill, now) >= 2) continue;
            total += Math.max(0, window + option.score - best);
        }
        double roll = boss.getRandom().nextDouble() * total;
        for (int i = 0; i < size; i++) {
            var option = options[i];
            if (change && p.missStreak(option.skill, now) >= 2) continue;
            roll -= Math.max(0, window + option.score - best);
            if (roll < 0) return option;
        }
        return null;
    }

    void started(int skill) { older = last; last = skill; }

    void finished(AbyssalOutcome outcome, long now) {
        if (outcome.skill == SWIPE) lastSwipe = now;
        if (outcome.profile.id.equals(evaluated) && outcome.skill == last)
            blockedSkill = outcome.success() ? NONE : outcome.skill;
    }

    private void log(int s, String detail) {
        if (WRConfig.debugAI.get()) trace.append(CLIPS[s]).append('=').append(detail).append(' ');
    }
    String trace() { return trace.toString(); }
}
