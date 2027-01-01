package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static com.bich.shenron.world.fracture.GuardianAttack.*;
import static com.bich.shenron.world.fracture.GuardianCombatConfig.*;

final class WitherTactics {
    enum State {IDLE, ACQUIRE_TARGET, CHASE, ORBIT, REPOSITION, WINDUP, COMMIT, EXECUTION, RECOVERY, STAGGER, PHASE_TRANSITION, DEAD}

    enum Pattern {DIRECT, STAGGERED, BURST, CROSSFIRE, INTERCEPT, SWEEP, RING}

    static final GuardianAttack[] SKILLS = {SKULLS, CHARGE, LASER, BARRAGE, POSSESSION, LIGHTNING,
            TRIPLE_DEATH_RAY, SOUL_IMPLOSION, SKULL_CONSTELLATION, PHANTOM_RUSH, DEATH_ZONE,
            SOUL_REAPER, NECROTIC_COMMAND, APOCALYPSE};

    private static net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> tag(String key) {
        return net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, key));
    }

    static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> IMMUNE = tag("wither_cant_possess");
    private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> FEARLESS = tag("not_scared_of_wither");
    private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> IGNORED = tag("wither_wont_attack");

    // At most one sample per four ticks. Invisible ticks neither add samples nor refresh the window.
    static final class History {
        private final long[] times = new long[20];
        private final double[] lanes = new double[20];
        private final byte[] habits = new byte[20];
        static final int BLOCK = 1, RETREAT = 2, RANGED = 4, CLOSE = 8, DODGE = 16;
        private double blockRate, retreatRate, rangedRate, closeRate, dodgeRate;
        private int count, cursor;
        private long next;

        void reset() {
            count = cursor = 0;
            next = 0;
        }

        double sample(long now, double value, int flags) {
            if (now >= next) {
                times[cursor] = now;
                lanes[cursor] = value;
                habits[cursor] = (byte)flags;
                cursor = (cursor + 1) % lanes.length;
                count = Math.min(lanes.length, count + 1);
                next = now + 4;
            }
            double total = 0, weight = 0;
            blockRate = retreatRate = rangedRate = closeRate = dodgeRate = 0;
            for (int i = 0; i < count; ++i) {
                double w = Math.max(0, 1 - (now - times[i]) / 80.);
                total += lanes[i] * w;
                if ((habits[i] & BLOCK) != 0) blockRate += w;
                if ((habits[i] & RETREAT) != 0) retreatRate += w;
                if ((habits[i] & RANGED) != 0) rangedRate += w;
                if ((habits[i] & CLOSE) != 0) closeRate += w;
                if ((habits[i] & DODGE) != 0) dodgeRate += w;
                weight += w;
            }
            // A single sighting must not count as a long-standing habit.
            double divisor = Math.max(4, weight);
            blockRate /= divisor;
            retreatRate /= divisor;
            rangedRate /= divisor;
            closeRate /= divisor;
            dodgeRate /= divisor;
            return weight > 0 ? total / weight : 0;
        }

        double preference(GuardianAttack skill) {
            return switch (skill) {
                case CHARGE -> 8 * retreatRate + 4 * rangedRate - 17 * blockRate - 6 * dodgeRate;
                case BARRAGE -> 8 * dodgeRate + 6 * blockRate + 4 * closeRate;
                case LASER -> 5 * rangedRate - 5 * closeRate;
                case SKULLS -> 5 * closeRate + 3 * dodgeRate;
                default -> 0;
            };
        }
    }

    static Vec3 lead(Vec3 velocity, Vec3 acceleration, double ticks, double precision) {
        double t = Math.clamp(ticks, 0, 32) * precision;
        double confidence = 1 - Math.min(.7, acceleration.length() * 7);
        return WitherFlight.limit(velocity.scale(t * confidence)
                .add(acceleration.scale(Math.min(16, .25 * t * t))), 12);
    }

    static final class Contact {
        final LivingEntity entity;
        private History history;
        Vec3 last = Vec3.ZERO, velocity = Vec3.ZERO, acceleration = Vec3.ZERO;
        long seen = -1, sampled = -1, reaction = -1;
        double threat, score, dodge, reflections;
        int airborne, shield, stationary;
        boolean visible, fleeing, healing, melee, ranged, elytra;
        float health;

        Contact(LivingEntity e) {
            entity = e;
        }

        void observe(WitherBoss boss, WitherFlight flight, long now) {
            if (sampled == now) return;
            int dt = sampled < 0 ? 1 : Math.clamp(now - sampled, 1, 100);
            sampled = now;
            threat *= Math.pow(.986, dt);
            reflections *= Math.pow(.996, dt);
            boolean sight = visible, heal = healing, close = melee, air = elytra;
            Vec3 at = entity.getBoundingBox().getCenter();
            visible = flight.visible(boss.getEyePosition(), at);
            if (visible) {
                if (history == null) history = new History();
                boolean reset = !sight || dt > 12 || at.distanceToSqr(last) > 2.4 * dt * 2.4 * dt;
                if (reset) {
                    history.reset();
                    velocity = Vec3.ZERO;
                    airborne = shield = stationary = 0;
                    dt = 1;
                }
                Vec3 motion = reset ? Vec3.ZERO : WitherFlight.limit(at.subtract(last).scale(1. / dt), 2.2);
                Vec3 radial = at.subtract(boss.position()).multiply(1, 0, 1).normalize();
                boolean braking = motion.dot(velocity) < 0 || motion.lengthSqr() < .001;
                acceleration = braking ? Vec3.ZERO : WitherFlight.limit(motion.subtract(velocity).scale(1. / dt), .085);
                velocity = braking ? motion.scale(.5) : velocity.lerp(motion, .76);
                double strafe = radial.cross(new Vec3(0, 1, 0)).dot(velocity);
                double lane = Mth.clamp(strafe * 5, -1, 1);
                fleeing = radial.dot(velocity) > .16;
                stationary = motion.lengthSqr() < .003 ? Math.min(80, stationary + dt) : 0;
                shield = entity.isBlocking() ? Math.min(80, shield + dt) : 0;
                healing = sight && entity.getHealth() > health || entity.isUsingItem() &&
                        (entity.getUseItem().getUseAnimation() == UseAnim.EAT
                                || entity.getUseItem().getUseAnimation() == UseAnim.DRINK);
                ranged = entity.getMainHandItem().getItem() instanceof BowItem
                        || entity.getMainHandItem().getItem() instanceof CrossbowItem
                        || entity.getUseItem().getItem() instanceof BowItem || entity.getUseItem().getItem() instanceof CrossbowItem;
                melee = boss.distanceToSqr(entity) < 36 && (!ranged || entity.swinging);
                int flags = (shield > 0 ? History.BLOCK : 0) | (fleeing ? History.RETREAT : 0)
                        | (ranged ? History.RANGED : 0) | (melee ? History.CLOSE : 0)
                        | (Math.abs(lane) > .5 ? History.DODGE : 0);
                dodge = lane * .54 + history.sample(now, lane, flags) * .46;
                health = entity.getHealth();
                elytra = entity.isFallFlying();
                boolean flying = elytra || entity instanceof Player p && p.getAbilities().flying;
                airborne = flying ? Math.min(80, airborne + dt) : 0;
                last = at;
                seen = now;
            } else {
                healing = fleeing = ranged = melee = elytra = false;
                airborne = shield = stationary = 0;
                velocity = acceleration = Vec3.ZERO;
                dodge = 0;
            }
            if (heal != healing || close != melee || air != elytra || sight != visible) reaction = now;
            double distance = boss.position().distanceTo(last);
            score = threat + (visible ? 22 : -Math.min(35, (now - seen) * .4))
                    + Math.max(0, 40 - distance * .45) + (entity instanceof Player ? 32 : 0)
                    + (healing ? 16 : 0) + (elytra ? 8 : 0) + (ranged ? 6 : 0) + (melee ? 9 : 0)
                    + (health <= 6 && visible ? 12 : 0);
        }

        Vec3 predict(double ticks) {
            return visible ? last.add(lead(velocity, acceleration, ticks, PRECISION.get())) : last;
        }
    }

    private final WitherBoss boss;
    private final ServerLevel level;
    private final WitherFlight flight;
    private static final int MAX_CONTACTS = 16;
    private final Map<UUID, Contact> memory = new HashMap<>();
    private final double[] results = new double[GuardianAttack.values().length];
    private final long[] reported = new long[results.length];
    private long scanAt, holdUntil, nextMobSearch, urgentUntil = -1;
    private int playerCursor;
    private Contact primary;
    private GuardianAttack previous = IDLE;
    private final Combo combo = new Combo();
    private final GuardianAttack[] top = new GuardianAttack[3];
    private final double[] scores = new double[top.length];
    State state = State.IDLE;

    WitherTactics(WitherBoss boss, WitherFlight flight) {
        this.boss = boss;
        this.level = (ServerLevel) boss.level();
        this.flight = flight;
    }

    boolean valid(LivingEntity e) {
        return e != null && e.level() == level && e.isAlive() && !e.isRemoved() && !e.isSpectator()
                && !(e instanceof Player p && p.isCreative()) && !(e instanceof WitherBoss) && !e.getType().is(IGNORED)
                && !boss.isAlliedTo(e) && !e.isAlliedTo(boss) && !e.getPersistentData().hasUUID(GuardianCombat.OWNER)
                && !(boss.getPersistentData().hasUUID(GuardianCombat.OWNER)
                && boss.getPersistentData().getUUID(GuardianCombat.OWNER).equals(e.getUUID()))
                && !(e instanceof Mob && (GuardianAppearance.marked(e) || GuardianAppearance.started(e) >= 0))
                && DomainBoundary.forEntity(boss) == DomainBoundary.forEntity(e)
                && DomainBoundary.at(level, e.blockPosition()) == DomainBoundary.forEntity(boss)
                && !(e instanceof com.bich.shenron.entity.ShenronBossEntity) && boss.canAttack(e)
                && e.distanceToSqr(boss) <= SIGHT.get() * SIGHT.get();
    }

    java.util.List<ServerPlayer> legionContacts() {
        return memory.values().stream().filter(c -> c.entity instanceof ServerPlayer && valid(c.entity))
                .map(c -> (ServerPlayer)c.entity).toList();
    }

    double legionThreat(ServerPlayer player, boolean hunter) {
        var contact = memory.get(player.getUUID());
        return contact == null ? 0 : Math.clamp(contact.score, -35, 90) * .45 + (hunter && contact.healing ? 30 : 0);
    }

    // Limit avoidance to the active encounter. No permanent goals on unrelated mobs.
    void repelBystanders(Mob recruit) {
        int budget = 6;
        for (var mob : level.getEntitiesOfClass(net.minecraft.world.entity.PathfinderMob.class,
                boss.getBoundingBox().inflate(32), m -> m != recruit && !m.isNoAi() && m.isAlive()
                        && !m.getType().is(FEARLESS) && !GuardianAppearance.marked(m)
                        && !m.getPersistentData().hasUUID(GuardianCombat.OWNER) && GuardianAppearance.started(m) < 0)) {
            if (budget-- == 0) break;
            var away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(mob, 16, 7, boss.position());
            if (away != null && boss.distanceToSqr(away) > boss.distanceToSqr(mob) && flight.loaded(mob.position(), away))
                mob.getNavigation().moveTo(away.x, away.y, away.z, 1.5);
        }
    }

    private Contact observe(LivingEntity e, long now, boolean priority) {
        Contact c = memory.get(e.getUUID());
        if (c != null && c.entity == e) {
            c.observe(boss, flight, now);
            return c;
        }
        c = new Contact(e);
        c.observe(boss, flight, now);
        if (!c.visible) return c;
        if (memory.size() >= MAX_CONTACTS) {
            Contact worst = null;
            for (var entry : memory.values()) {
                if (entry == primary) continue;
                if (worst == null || entry.score < worst.score) worst = entry;
            }
            if (worst == null || !priority && worst.score >= c.score) return c;
            memory.remove(worst.entity.getUUID());
        }
        memory.put(e.getUUID(), c);
        return c;
    }

    Contact remember(LivingEntity e, long now) {
        return observe(e, now, true);
    }

    private void react(long now) {
        scanAt = Math.min(scanAt, now);
        urgentUntil = now + 1;
    }

    boolean urgent(long now) {
        return now <= urgentUntil;
    }

    void hurt(ServerPlayer player, float damage, long now) {
        if (!(damage > 0) || !valid(player)) return;
        Contact c = remember(player, now);
        if (c.seen < 0) return;
        c.threat = Math.min(110, c.threat + damage * 1.6);
        react(now);
    }

    void reflected(LivingEntity e, long now) {
        if (!valid(e)) return;
        Contact c = remember(e, now);
        if (c.seen < 0) return;
        c.reflections = Math.min(4, c.reflections + 1);
        react(now);
    }

    Contact perceive(long now, boolean locked) {
        return perceive(now, locked, GuardianCombat.phaseFor(boss));
    }

    Contact perceive(long now, boolean locked, int phase) {
        if (primary != null && !valid(primary.entity)) {
            memory.remove(primary.entity.getUUID());
            primary = null;
            resetCombo();
            react(now);
        }
        if (primary != null && now - primary.sampled >= 2) {
            primary.observe(boss, flight, now);
            if (primary.reaction == now) react(now);
        }
        if (now < scanAt) return primary;
        scanAt = now + WitherPhaseProfile.of(phase).decision();
        if (primary == null) state = State.ACQUIRE_TARGET;
        for (var it = memory.values().iterator(); it.hasNext(); ) {
            var c = it.next();
            if (!valid(c.entity) || now - c.seen > 100) {
                it.remove();
                continue;
            }
            c.observe(boss, flight, now);
        }
        var players = level.players();
        for (int i = 0, count = Math.min(12, players.size()); i < count; ++i) {
            if (playerCursor >= players.size()) playerCursor = 0;
            var p = players.get(playerCursor++);
            if (!memory.containsKey(p.getUUID()) && valid(p)) observe(p, now, false);
        }
        if (primary == null && valid(boss.getTarget())) remember(boss.getTarget(), now);
        if (memory.isEmpty() && now >= nextMobSearch) {
            nextMobSearch = now + 20;
            for (var mob : level.getEntitiesOfClass(Mob.class, boss.getBoundingBox().inflate(24),
                    e -> !e.getType().is(EntityTypeTags.UNDEAD) && valid(e))) {
                remember(mob, now);
                if (memory.size() >= 4) break;
            }
        }
        Contact best = null;
        for (var c : memory.values()) {
            if (best == null || c.score > best.score) best = c;
        }
        if (!locked && (primary == null || memory.get(primary.entity.getUUID()) != primary
                || best != null && best != primary && (now >= holdUntil && best.score > primary.score + 12
                || best.visible && !primary.visible && now - primary.seen > 12))) {
            if (primary != best) {
                resetCombo();
                urgentUntil = now;
                holdUntil = now + 46 - phase * 6;
            }
            primary = best;
        }
        if (!locked && primary != null && !primary.visible && now - primary.seen > 16) resetCombo();
        return primary;
    }

    Contact side(Contact main, int slot, Contact other) {
        if (main == null) return null;
        Contact best = main;
        double threshold = main.visible ? main.score * .55 + (slot == 1 && main.healing ? 55 : 0) : -100;
        for (var c : memory.values()) {
            if (c == main || !c.visible || c.last.distanceTo(boss.position()) > range(SKULLS)
                    || !(c.entity instanceof Player) || !valid(c.entity)) continue;
            Vec3 relative = c.last.subtract(boss.position()).yRot(boss.yBodyRot * Mth.DEG_TO_RAD);
            double role = slot == 1 ? (c.healing ? 42 : 0) + (c.elytra ? 14 : 0) : c.fleeing ? 18 : 7;
            double score = c.score + role - (c == other ? 54 : 0) + (relative.x * (slot == 1 ? 1 : -1) > 0 ? 3 : 0);
            if (score > threshold) {
                threshold = score;
                best = c;
            }
        }
        return best;
    }

    static double utility(GuardianAttack skill, int phase, double d, boolean flying, boolean blocked,
                          boolean circling, boolean escaping, boolean healing, boolean still) {
        if (phase < skill.witherMinimumPhase()) return -1000;
        return switch (skill) {
            case SKULLS -> 41 + (healing ? 42 : 0) + (circling ? 9 : 0) + (d < 8 ? 10 : 0);
            case LASER -> 33 + (d >= 16 ? 22 : 0) + (flying ? 16 : 0) + (still ? 12 : 0)
                    - (d < 7 ? 25 : 0) - (circling ? 9 : 0);
            case CHARGE -> phase < 2 ? -1000 : 32 + (phase == 2 ? 14 : 6)
                    + (d < 17 ? 16 : 0) + (escaping ? 23 : 0) - (blocked ? 43 : 0) - (d > 32 ? 23 : 0);
            case BARRAGE -> 29 + 6 * phase + (circling || blocked ? 22 : 0)
                    + (still ? 9 : 0) - (flying ? 25 : 0) - (d > 32 ? 26 : 0);
            case POSSESSION -> (phase >= 2 ? 78 : 48) + (blocked ? 12 : 0) - (flying ? 26 : 0);
            case LIGHTNING -> flying ? 84 : -1000;
            case TRIPLE_DEATH_RAY -> 50 + (d > 16 ? 19 : 0) + (still ? 10 : 0) - (blocked ? 15 : 0);
            case SOUL_IMPLOSION -> 49 + (d < 20 ? 17 : 0) + (blocked ? 15 : 0) - (escaping ? 16 : 0);
            case SKULL_CONSTELLATION -> 54 + (circling ? 15 : 0) + (healing ? 17 : 0);
            case PHANTOM_RUSH -> 48 + (escaping || flying ? 25 : 0) - (blocked ? 21 : 0);
            case DEATH_ZONE -> 50 + (blocked || still ? 24 : 0) - (flying ? 24 : 0);
            case SOUL_REAPER -> 77;
            case NECROTIC_COMMAND -> 66 + (healing || escaping ? 13 : 0);
            case APOCALYPSE -> 63 + (still || blocked ? 18 : 0);
            default -> -1000;
        };
    }

    private boolean feasible(GuardianAttack skill, Contact c, WitherPhaseProfile profile, double d,
                             java.util.function.Predicate<GuardianAttack> available, boolean capacity) {
        return switch (skill) {
            case CHARGE -> profile.chargeSpeed() > 0 && d >= 4 && d <= 42 &&
                    flight.chargeClear(flight.chargeAim(c.predict(Math.min(12, d / profile.chargeSpeed()))));
            case BARRAGE -> capacity && d <= 48 && flight.free(new Vec3(0, 2.5, 0));
            case SKULLS -> capacity;
            case LIGHTNING -> c.entity instanceof ServerPlayer && c.airborne >= 20 &&
                    flight.visible(c.last, c.last.add(0, 4, 0));
            case POSSESSION, SOUL_REAPER, NECROTIC_COMMAND, SOUL_IMPLOSION, DEATH_ZONE, APOCALYPSE, PHANTOM_RUSH,
                    TRIPLE_DEATH_RAY -> available.test(skill);
            case SKULL_CONSTELLATION -> capacity && available.test(skill);
            case LASER -> true;
            default -> false;
        };
    }

    // Only choose among actions close to the best score, with tighter selection in late phases.
    static int pick(double[] scores, int count, int phase, double random) {
        double tolerance = 18 - 3 * phase, weight = 0;
        for (int i = 0; i < count; ++i)
            weight += Math.max(0, 1 - (scores[0] - scores[i]) / tolerance);
        double roll = random * weight;
        for (int i = 0; i < count; ++i) {
            roll -= Math.max(0, 1 - (scores[0] - scores[i]) / tolerance);
            if (roll < 0) return i;
        }
        return 0;
    }

    GuardianAttack choose(Contact c, int phase, long now, long[] ready,
                          java.util.function.Predicate<GuardianAttack> available, boolean capacity) {
        if (c == null || !valid(c.entity) || reposition(now) && ready[LASER.ordinal()] <= now + 12) return IDLE;
        c.observe(boss, flight, now);
        if (!c.visible) return IDLE;
        double d = boss.position().distanceTo(c.last);
        int count = 0, nearby = 0;
        var profile = WitherPhaseProfile.of(phase);
        for (var other : memory.values())
            if (other != c && other.visible && c.last.distanceToSqr(other.last) <= 36 && valid(other.entity)) nearby++;
        for (var skill : SKILLS) {
            int i = skill.ordinal();
            if (!enabled(skill) || phase < skill.witherMinimumPhase() || now < ready[i] || d > range(skill)
                    || !feasible(skill, c, profile, d, available, capacity)) continue;
            double value = utility(skill, phase, d, c.airborne >= 20, c.shield >= 10, Math.abs(c.dodge) > .35,
                    c.fleeing, c.healing, c.stationary > 18);
            int time = profile.windup(skill, false) + (skill == SKULLS ? WitherVolley.travelTicks(d, false) : 0);
            value -= Math.min(16, c.acceleration.length() * time * (skill == BARRAGE ? 1 : 4));
            value += switch (skill) {
                case SKULLS -> (c.ranged ? 6 : 0) - c.reflections * 2;
                case BARRAGE -> Math.min(27, 14 * nearby);
                case LASER -> (c.ranged ? 6 : 0) + (c.elytra ? 8 : 0);
                case CHARGE -> (c.ranged ? 6 : 0) - (flight.stuck() > 0 ? 10 : 0);
                case LIGHTNING -> Math.min(14, 7 * nearby);
                default -> 0;
            };
            value += c.history.preference(skill) + effectiveness(skill, now) - (skill == previous ? 14 : 0)
                    + Math.min(22, Math.max(0, now - ready[i]) / 20.0);
            if (skill == combo.follow && now < combo.until) value += phase == 3 ? 34 : 27;
            if (value <= 0) continue;
            int at = count;
            while (at > 0 && scores[at - 1] < value) {
                if (at < top.length) {
                    scores[at] = scores[at - 1];
                    top[at] = top[at - 1];
                }
                --at;
            }
            if (at < top.length) {
                scores[at] = value;
                top[at] = skill;
                count = Math.min(count + 1, top.length);
            }
        }
        return count == 0 ? IDLE : top[pick(scores, count, phase, boss.getRandom().nextDouble())];
    }

    Pattern pattern(Contact c, GuardianAttack skill, int phase, long now) {
        if (skill == BARRAGE) return c.fleeing ? Pattern.INTERCEPT : c.shield > 8 ? Pattern.RING
                : Math.abs(c.dodge) > .3 ? Pattern.SWEEP : Pattern.DIRECT;
        if (Math.abs(c.dodge) > .35 || c.shield > 8 || combo.follow == SKULLS && now < combo.until) return Pattern.CROSSFIRE;
        if (c.fleeing || c.airborne > 10) return Pattern.INTERCEPT;
        if (phase == 3 && c.stationary > 15) return Pattern.BURST;
        return phase == 1 ? Pattern.DIRECT : Pattern.STAGGERED;
    }

    double effectiveness(GuardianAttack skill, long now) {
        int i = skill.ordinal();
        return results[i] * Math.pow(.995, Math.max(0, now - reported[i]));
    }

    // Track just the current link. A late skull can earn a follow-up until another cast begins.
    static final class Combo {
        private long id, until, rest, repositionUntil;
        private int length;
        private GuardianAttack active = IDLE, follow = IDLE;
        private boolean complete, resolved, success, interrupt, crossfire;
        private GuardianAttack opening = IDLE;

        void reset() {
            length = 0;
            active = follow = IDLE;
            opening = IDLE;
            until = repositionUntil = 0;
            complete = resolved = success = interrupt = crossfire = false;
        }

        void start(long cast, GuardianAttack skill, long now) {
            int depth = skill == follow && now < until ? length + 1 : 1;
            var first = depth == 1 ? skill : opening;
            reset();
            length = depth;
            opening = first;
            active = skill;
            id = cast;
        }

        void finish(long cast, GuardianAttack skill, Pattern pattern, int maximum, long now, int delay) {
            if (cast != id || skill != active || complete) return;
            if (length >= maximum) {
                rest = now + delay;
                reset();
                return;
            }
            complete = true;
            crossfire = pattern == Pattern.CROSSFIRE;
            until = now + 65;
            grant(now);
        }

        void result(long cast, GuardianAttack skill, boolean hit, boolean heal, long now) {
            if (cast < 0) {
                if (hit && heal && now >= rest && (active == IDLE || complete)) {
                    reset();
                    length = 1;
                    follow = LASER;
                    repositionUntil = now + 12;
                    until = now + 65;
                }
                return;
            }
            if (cast != id || skill != active || resolved) return;
            resolved = true;
            success = hit;
            interrupt = heal;
            grant(now);
        }

        private void grant(long now) {
            if (!complete || !resolved || !success || now >= until || now < rest) return;
            follow = switch (active) {
                case SKULLS -> interrupt ? LASER : CHARGE;
                case BARRAGE, LIGHTNING -> LASER;
                case POSSESSION -> NECROTIC_COMMAND;
                case NECROTIC_COMMAND -> opening == POSSESSION ? BARRAGE : DEATH_ZONE;
                case DEATH_ZONE -> SKULLS;
                case SOUL_REAPER -> SKULL_CONSTELLATION;
                case CHARGE -> length > 1 ? SKULLS : IDLE;
                default -> IDLE;
            };
            if (active == SKULLS && interrupt) repositionUntil = now + 12;
            if (active == SKULLS && crossfire) until += 10;
        }

        GuardianAttack planned(long now) {
            if (now >= until) return IDLE;
            return follow;
        }
    }

    void result(long cast, GuardianAttack skill, double quality, boolean hit, boolean heal, long now) {
        result(cast, skill, quality, hit, heal, now, null);
    }

    void result(long cast, GuardianAttack skill, double quality, boolean hit, boolean heal, long now, UUID victim) {
        int i = skill.ordinal();
        double impact = cast < 0 ? 1.5 : 9;
        results[i] = Math.clamp(effectiveness(skill, now) * (cast < 0 ? .9 : .6)
                + Math.clamp(quality, -1, 1) * impact, -17, 13);
        reported[i] = now;
        if (cast < 0 && (!heal || WitherPhaseProfile.of(GuardianCombat.phaseFor(boss)).maxCombo() < 2)) return;
        boolean same = victim == null || primary != null && victim.equals(primary.entity.getUUID());
        combo.result(cast, skill, hit && same, heal && same, now);
    }

    void started(long cast, GuardianAttack skill, long now) {
        combo.start(cast, skill, now);
    }

    void completed(long cast, GuardianAttack skill, Pattern pattern, int phase, long now) {
        previous = skill;
        combo.finish(cast, skill, pattern, WitherPhaseProfile.of(phase).maxCombo(), now, COMBO_DELAY.get());
    }

    void resetCombo() {
        combo.reset();
    }

    GuardianAttack planned(long now) {
        return combo.planned(now);
    }

    boolean reposition(long now) {
        return now < combo.repositionUntil && enabled(LASER);
    }

    void clear() {
        state = boss.isAlive() ? State.IDLE : State.DEAD;
        resetCombo();
        primary = null;
        memory.clear();
    }
}
