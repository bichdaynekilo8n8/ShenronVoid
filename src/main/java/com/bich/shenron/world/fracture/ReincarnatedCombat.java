package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import java.util.*;

import static com.bich.shenron.world.fracture.GuardianAttack.*;
import static com.bich.shenron.world.fracture.GuardianCombatConfig.*;

import com.bich.shenron.world.fracture.WitherTactics.Contact;
import com.bich.shenron.world.fracture.WitherTactics.Pattern;
import com.bich.shenron.world.fracture.WitherTactics.State;

/**
 * Owned by one live GuardianEncounter. All deadlines use server game time.
 */
final class ReincarnatedCombat {
    private final WitherBoss boss;
    private final ServerLevel level;
    private final WitherTactics tactics;
    private final WitherFlight flight;
    private final WitherVolley volley;
    private final Set<UUID> hit = new HashSet<>();
    private final long[] ready = new long[GuardianAttack.values().length];
    private final CompoundTag timers;
    private final WitherLegion legion;
    private final WitherTechniques techniques;
    private final WitherLegionRules.HealingBudget healing = new WitherLegionRules.HealingBudget();

    private record FlightLock(net.minecraft.world.item.Item item, long until) {
    }

    private final Map<UUID, FlightLock> grounded = new HashMap<>();

    private GuardianAttack action = IDLE;
    private Pattern pattern = Pattern.DIRECT;
    private long start, recoverUntil, decisionAt, nextHit, lastBeam, lostSince = -1;
    private int phase;
    private WitherCast cast;
    private long lastTick = Long.MIN_VALUE;
    private enum Stop { COMPLETE, TARGET_LOST, INTERRUPTED, OBSTRUCTED, TIMEOUT, PHASE_CHANGE }
    private boolean dangerous, landed, parried;
    private net.minecraft.world.damagesource.DamageSource chargingHit;
    private LivingEntity chargingVictim;
    private Vec3 chargingFrom, rush, aim;
    private double rushLength;
    private Contact locked;

    ReincarnatedCombat(WitherBoss boss, long now) {
        this(boss, now, GuardianCombat.phaseFor(boss));
    }

    ReincarnatedCombat(WitherBoss boss, long now, int previousPhase) {
        this.boss = boss;
        level = (ServerLevel) boss.level();
        flight = new WitherFlight(boss);
        tactics = new WitherTactics(boss, flight);
        volley = new WitherVolley(boss, flight, tactics);
        boss.getNavigation().stop();
        boss.setInvulnerableTicks(0);
        boss.setAlternativeTarget(0, 0);
        boss.setDeltaMovement(Vec3.ZERO);
        boss.setZza(0);
        boss.setXxa(0);
        boss.setYya(0);
        var data = boss.getPersistentData();
        timers = data.getCompound("ShenronWitherTimers");
        data.put("ShenronWitherTimers", timers);
        healing.load(timers);
        legion = new WitherLegion(boss, flight, tactics, volley, timers, now);
        techniques = new WitherTechniques(boss, flight, volley, tactics, legion, timers);
        phase = phase(boss.getHealth() / boss.getMaxHealth(), previousPhase);
        var profile = WitherPhaseProfile.of(phase);
        for (var skill : WitherTactics.SKILLS) {
            long due = timers.contains(skill.name()) ? timers.getLong(skill.name()) :
                    now + (skill == BARRAGE || skill == LASER ? profile.cooldown(skill) : 0);
            schedule(skill, Math.clamp(due, now, now + 7500));
        }
        recoverUntil = Math.clamp(timers.getLong("Recovery"), now, now + 300);
    }

    private void schedule(GuardianAttack skill, long due) {
        ready[skill.ordinal()] = due;
        timers.putLong(skill.name(), due);
    }

    static int phase(float ratio, int previous) {
        return WitherPhaseProfile.advance(ratio, previous);
    }

    boolean controls(WitherBoss entity) { return boss == entity && entity.level() == level; }

    int damagePhase(int fallback) {
        return cast == null ? fallback : cast.profile().phase();
    }

    boolean ownsServant(Entity entity) { return legion.tracks(entity); }
    void servantDeparted(Mob mob) { legion.departed(mob); }

    boolean permitsHit(LivingEntity target) {
        var domain = DomainBoundary.forEntity(boss);
        return tactics.valid(target) && DomainBoundary.at(level, target.blockPosition()) == domain
                && (domain == null || domain.fighting() && (target instanceof ServerPlayer ? domain.applies(target)
                : domain.fits(target.getBoundingBox())));
    }

    void servantImpact(ProjectileImpactEvent event) { volley.servantImpact(event); }

    void before(WitherSkull skull, LivingEntity victim) { volley.before(skull, victim); }
    void applied(WitherSkull skull, LivingEntity victim, float damage) { volley.applied(skull, victim, damage); }

    void hurt(ServerPlayer player, float damage, long now) {
        tactics.hurt(player, damage, now);
    }

    private void advance(GuardianEncounter encounter, long now) {
        float health = boss.getHealth() / boss.getMaxHealth();
        boolean armor = WitherPhaseProfile.powered(health, encounter.witherArmor);
        phase = phase(health, encounter.combatPhase);
        if (armor != encounter.witherArmor) {
            GuardianAppearance.armor(boss, armor);
            encounter.witherArmor = armor;
            FractureData.get(level.getServer()).setDirty();
        }
        if (phase == encounter.combatPhase) return;
        encounter.combatPhase = phase;
        encounter.witherTransition = true;
        FractureData.get(level.getServer()).setDirty();
        tactics.resetCombo();
        if (locked != null && now - start < cast.commit()) finish(now, Stop.PHASE_CHANGE);
        var previous = GuardianAppearance.combat(boss);
        publish(previous.from(), previous.to());
    }

    void tick(GuardianEncounter encounter, long now) {
        if (lastTick == now) return;
        lastTick = now;
        if ((now & 3) == 0) volley.prune();
        advance(encounter, now);
        var profile = WitherPhaseProfile.of(phase);
        if (boss.getInvulnerableTicks() != 0) boss.setInvulnerableTicks(0);
        if (boss.getAlternativeTarget(0) != 0) boss.setAlternativeTarget(0, 0);
        var primary = tactics.perceive(now, locked != null, phase);
        if (locked != null && tactics.valid(locked.entity) && now - locked.sampled >= 2)
            locked.observe(boss, flight, now);
        var c = locked == null ? primary : locked;
        if (c != null && (!tactics.valid(c.entity) || c.seen < 0)) c = null;
        LivingEntity target = c == null ? null : c.entity;
        if (boss.getTarget() != target) boss.setTarget(target);
        upkeep(now);
        legion.tick(phase, now);
        if (now % 40 == 0) tactics.repelBystanders(null);
        if (action != IDLE) {
            long elapsed = now - start;
            if (elapsed < 0 || elapsed > cast.duration()) finish(now, Stop.TIMEOUT);
            else if (elapsed == cast.duration()) {
                if (action == STAGGER) repel();
                finish(now, Stop.COMPLETE);
            } else if (locked != null) {
                if (!enabled(action)) finish(now, Stop.INTERRUPTED);
                else if (c == null) finish(now, Stop.TARGET_LOST);
                else if (elapsed < cast.commit() && (boss.position().distanceTo(c.last) > range(action) + 5
                        || !c.visible && now - c.seen > 8)) finish(now, Stop.OBSTRUCTED);
            }
        }
        if (action == IDLE && encounter.witherTransition && now >= recoverUntil) {
            encounter.witherTransition = false;
            FractureData.get(level.getServer()).setDirty();
            tactics.resetCombo();
            enter(PHASE, now);
            publish(boss.position(), boss.position());
        }
        if (action == IDLE && now >= recoverUntil && (now >= decisionAt || tactics.urgent(now)) && c != null) {
            decisionAt = now + profile.decision();
            var selected = c;
            var skill = tactics.choose(c, phase, now, ready,
                    candidate -> candidate == POSSESSION ? legion.canSummon(selected.entity, phase, now)
                            : techniques.available(candidate, selected), volley.capacity());
            if (skill != IDLE) begin(skill, target, now);
        }
        int age = (int) (now - start);
        if (c != null && action != LASER && action != CHARGE && action != STAGGER && action != PHASE && action != PHANTOM_RUSH) {
            Vec3 d = c.last.subtract(boss.getEyePosition());
            face(Mth.approachDegrees(boss.yBodyRot, yaw(d), (float)profile.bodyTurn()),
                    Mth.approachDegrees(boss.getXRot(), pitch(d), (float)profile.headTurn()));
        }
        if (action == IDLE) {
            var movement = flight.move(c, phase, now, false, tactics.planned(now),
                    tactics.reposition(now) && ready[LASER.ordinal()] <= now + 12);
            tactics.state = now < recoverUntil ? State.RECOVERY : c == null ? State.ACQUIRE_TARGET : movement;
            volley.track(c, phase, false, pattern, now, c != null && enabled(SKULLS) && now >= recoverUntil, false);
        } else {
            var snapshot = cast.profile();
            int windup = cast.windup();
            tactics.state = age < cast.commit() ? State.WINDUP : age < windup ? State.COMMIT
                    : cast.firing(age) ? State.EXECUTION : State.RECOVERY;
            if (enabled(SKULLS) && !encounter.witherTransition && age < cast.activeEnd()
                    && (action == LASER || action == POSSESSION || action == LIGHTNING))
                volley.sides(c, snapshot.phase(), now);
            switch (action) {
                case STAGGER -> {
                    tactics.state = State.STAGGER;
                    boss.setDeltaMovement(Vec3.ZERO);
                }
                case PHASE -> {
                    tactics.state = State.PHASE_TRANSITION;
                    brake();
                }
                case LASER -> laser(c, age, now);
                case CHARGE -> charge(c, age, now);
                case BARRAGE -> {
                    if (!c.visible && now - c.seen >= 15) {
                        finish(now, Stop.OBSTRUCTED);
                        break;
                    }
                    if (age < cast.rise()) flight.move(c, snapshot.phase(), now, true);
                    else brake();
                    if (age == cast.rise()) boss.playSound(ReincarnatedSounds.boss("barrage"), 15, 1);
                    if (age < cast.activeEnd()) volley.barrage(c, pattern, age - windup, now);
                }
                case SKULLS -> {
                    flight.move(c, snapshot.phase(), now, false);
                    boolean fired = volley.track(c, snapshot.phase(), dangerous, pattern, now,
                            !encounter.witherTransition, cast.firing(age));
                    if (age >= windup) finish(now, fired ? Stop.COMPLETE : Stop.OBSTRUCTED);
                }
                case LIGHTNING -> {
                    brake();
                    if (age < cast.commit() && c.visible) {
                        aim = c.predict(windup - age);
                        if (age % 3 == 0 || age + 1 == cast.commit()) publish(volley.muzzle(0), aim);
                    }
                    volley.point(0, aim.subtract(volley.muzzle(0)), (float)snapshot.headTurn());
                    if (age >= windup) {
                        if (target instanceof ServerPlayer p && c.visible && c.airborne >= 20 && p.distanceToSqr(aim) < 9
                                && flight.visible(boss.getEyePosition(), aim)) lightning(p, now);
                        finish(now, Stop.COMPLETE);
                    }
                }
                case POSSESSION -> {
                    brake();
                    if (legion.summonTick(target, now, start + cast.activeEnd())) {
                        landed = true;
                        publish(volley.muzzle(0), aim);
                    }
                }
                case TRIPLE_DEATH_RAY, SOUL_IMPLOSION, SKULL_CONSTELLATION, PHANTOM_RUSH,
                        DEATH_ZONE, SOUL_REAPER, NECROTIC_COMMAND, APOCALYPSE -> {
                    brake();
                    landed |= techniques.tick(cast, c, age, now);
                }
                default -> throw new IllegalStateException("Unexpected Wither action " + action);
            }
        }
        volley.sync(now);
        GuardianAppearance.legion(boss, legion.live(), WitherLegionRules.cap(phase), legion.planned(), legion.summoned());
        if (GuardianAppearance.combat(boss).phase() != phase) publish(boss.position(), boss.position());
        if (DEBUG.get() && now % 20 == 0) ShenronMod.LOGGER.info(
                "Wither {} phase={} state={} action={} target={} score={} los={} velocity={} blocked={} projectiles={} legion={} ready={}",
                boss.getId(), phase, tactics.state, action, target == null ? 0 : target.getId(), c == null ? 0 : c.score, c != null && c.visible,
                boss.getDeltaMovement(), flight.stuck(), volley.count(), legion.live(), Arrays.toString(ready));
    }

    private void repel() {
        for (var e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(16), tactics::valid)) {
            Vec3 delta = e.position().subtract(boss.position());
            if (!flight.visible(boss.getEyePosition(), e.getEyePosition())) continue;
            Vec3 push = WitherFlight.limit(delta.scale(25 / Math.max(1, delta.horizontalDistanceSqr())), 1.25);
            e.push(push.x, 1.25, push.z);
            e.hurtMarked = true;
        }
    }

    private void enter(GuardianAttack skill, long now) {
        action = skill;
        start = now;
        cast = WitherCast.begin(skill, phase, now, dangerous);
        timers.putLong("Recovery", cast.readyAfter(cast.end()));
    }

    void begin(GuardianAttack skill, LivingEntity target, long now) {
        if (action != IDLE || now < recoverUntil || now < ready[skill.ordinal()] || !tactics.valid(target)
                || !enabled(skill) || phase < skill.witherMinimumPhase()) return;
        var contact = tactics.remember(target, now);
        if (!contact.visible || boss.position().distanceTo(contact.last) > range(skill)) return;
        if (skill == POSSESSION && !legion.prepare(target, phase, now, WitherPhaseProfile.of(phase).windup(skill, false))) return;
        if (skill.witherTechnique() && !techniques.begin(WitherCast.begin(skill, phase, now, false), contact)) return;
        locked = contact;
        hit.clear();
        lostSince = -1;
        nextHit = now;
        landed = false;
        pattern = tactics.pattern(locked, skill, phase, now);
        dangerous = skill == SKULLS && !locked.healing && phase != 3 && boss.getRandom().nextDouble() < .33 / (1 + 3 * locked.reflections);
        enter(skill, now);
        tactics.started(cast.id(), skill, now);
        if (skill == SKULLS || skill == BARRAGE || skill == SKULL_CONSTELLATION) volley.begin(cast);
        aim = locked.last;
        if (skill == CHARGE) {
            rush = null;
            chargingFrom = boss.getBoundingBox().getCenter();
            boss.playSound(ReincarnatedSounds.boss("charge"), 7.5F, 1);
        } else if (skill == LIGHTNING) {
            aim = locked.predict(cast.windup());
            boss.playSound(net.minecraft.sounds.SoundEvents.TRIDENT_THUNDER.value(), .7F, 1.6F);
        }
        // On unload the interrupted skill still owes its cooldown. Completion replaces this deadline.
        schedule(skill, cast.end() + cast.cooldown());
        if (skill.witherTechnique()) techniques.initial(cast);
        else publish(volley.muzzle(0), aim);
    }

    private void finish(long now, Stop reason) {
        if (action == CHARGE || action == PHANTOM_RUSH) boss.setDeltaMovement(Vec3.ZERO);
        if (action == POSSESSION) legion.stopWave();
        if (action.witherTechnique()) techniques.clear();
        boolean interrupted = reason != Stop.COMPLETE;
        if (action != PHASE && action != STAGGER) {
            if (!interrupted) tactics.completed(cast.id(), action, pattern, cast.profile().phase(), now);
            if (action == BARRAGE || action == SKULLS || action == SKULL_CONSTELLATION) {
                volley.finish(now, interrupted);
                pattern = Pattern.DIRECT;
            } else if (!interrupted) {
                tactics.result(cast.id(), action, landed ? 1 : -1, landed, false, now);
            }
            if (interrupted) tactics.resetCombo();
            schedule(action, now + cast.cooldown());
        }
        recoverUntil = cast.readyAfter(now);
        timers.putLong("Recovery", recoverUntil);
        action = IDLE;
        cast = null;
        locked = null;
        start = now;
        tactics.state = State.RECOVERY;
        publish(boss.position(), boss.position());
    }

    private void publish(Vec3 from, Vec3 to) {
        GuardianAppearance.combat(boss, new GuardianAppearance.Combat(action, phase, start, from, to,
                (float) range(action), action == POSSESSION ? legion.nextBatch() : cast == null || cast.windup() == 0 ? -1 : cast.release(),
                cast == null ? 0 : cast.windup()));
    }

    private void brake() {
        Vec3 slowed = boss.getDeltaMovement().scale(.58);
        boss.setDeltaMovement(slowed.lengthSqr() > 1e-6 && flight.free(slowed) ? slowed : Vec3.ZERO);
    }

    private static float yaw(Vec3 d) {
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    private static float pitch(Vec3 d) {
        return (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
    }

    private void face(float y, float x) {
        boss.setYRot(y);
        boss.setYBodyRot(y);
        boss.setYHeadRot(y);
        boss.setXRot(x);
    }

    void impact(ProjectileImpactEvent event, WitherSkull skull) {
        volley.impact(event, skull);
    }

    private void laser(Contact c, int age, long now) {
        brake();
        boolean fire = cast.firing(age);
        Vec3 origin = volley.muzzle(0);
        double distance = origin.distanceTo(c.last);
        var profile = cast.profile();
        if (!fire && distance > range(LASER) + 1) {
            finish(now, Stop.OBSTRUCTED);
            return;
        }
        // Hold the telegraphed bearing across commit. A sustained beam can only sweep at its configured rate.
        if (c.visible && (age < cast.commit() || age > cast.windup())) {
            Vec3 desired = c.predict(fire ? 1.5 : Math.min(cast.windup() - age, 6)).subtract(origin);
            if (fire && Math.abs(c.dodge) > .4) desired = desired.add(desired.cross(new Vec3(0, 1, 0)).normalize()
                    .scale(.6 * c.dodge * Math.sin((age - cast.windup()) * .12)));
            double rate = fire ? LASER_TURN.get() * (profile.phase() == 3 ? 1.2 : 1) / (1 + distance / 120)
                    : profile.bodyTurn();
            volley.point(0, desired, (float)Math.min(profile.headTurn(), rate));
        }
        Vec3 dir = volley.direction(0);
        face(Mth.approachDegrees(boss.yBodyRot, yaw(dir), (float)profile.bodyTurn()), pitch(dir));
        origin = volley.muzzle(0);
        if (!flight.visible(boss.getEyePosition(), origin)) {
            finish(now, Stop.OBSTRUCTED);
            return;
        }
        double length = range(LASER);
        Vec3 far = origin.add(dir.scale(length));
        while (length > 0 && !flight.loaded(origin, far)) {
            length = Math.max(0, length - 8);
            far = origin.add(dir.scale(length));
        }
        var terrain = flight.clip(origin, far);
        Vec3 end = terrain.getLocation();
        if (!c.visible) {
            if (lostSince < 0) lostSince = Math.max(now, cast.release());
            if (now - lostSince > 18) {
                finish(now, landed ? Stop.COMPLETE : Stop.OBSTRUCTED);
                return;
            }
        } else lostSince = -1;
        if (fire) {
            LivingEntity victim = null;
            double radius = LASER.beamRadius();
            for (var e : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, end).inflate(radius), tactics::valid)) {
                AABB box = e.getBoundingBox().inflate(radius);
                Vec3 point = box.contains(origin) ? origin : box.clip(origin, end).orElse(null);
                if (point != null && flight.visible(origin, e.getBoundingBox().getCenter())) {
                    end = point;
                    victim = e;
                }
            }
            if (victim != null && now >= nextHit) {
                nextHit = now + LASER_INTERVAL.get();
                if (victim.hurt(level.damageSources().indirectMagic(boss, boss), damage(LASER))) {
                    landed = true;
                    victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 400), boss);
                }
            } else if (victim == null && terrain.getType() == HitResult.Type.BLOCK && now % 6 == 0) {
                DomainRules.ignite(boss, terrain.getBlockPos().relative(terrain.getDirection()));
            }
        }
        var previous = GuardianAppearance.combat(boss);
        if (age == cast.windup() || age == 0 || now - lastBeam >= 2 &&
                (previous.from().distanceToSqr(origin) > .0064 || previous.to().distanceToSqr(end) > .0064)) {
            publish(origin, end);
            lastBeam = now;
        }
    }

    void blocked(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (chargingHit == event.getDamageSource() && chargingVictim == event.getEntity()
                && event.getBlocked() && event.getBlockedDamage() > 0 && chargingVictim.isBlocking()
                && chargingFrom.subtract(chargingVictim.position()).multiply(1, 0, 1).normalize()
                .dot(chargingVictim.getViewVector(1)) > .2) parried = true;
    }

    private void charge(Contact c, int age, long now) {
        Vec3 center = boss.getBoundingBox().getCenter();
        var profile = cast.profile();
        if (age < cast.windup()) brake();
        if (rush == null) {
            if (age < cast.commit() && c.visible) {
                double travel = center.distanceTo(c.last) / profile.chargeSpeed();
                aim = flight.chargeAim(c.predict(cast.windup() - age + travel));
            }
            Vec3 delta = aim.subtract(center);
            face(Mth.approachDegrees(boss.yBodyRot, yaw(delta), (float)profile.bodyTurn()),
                    Mth.approachDegrees(boss.getXRot(), pitch(delta), (float)profile.headTurn()));
            if (age % 3 == 0 || age == cast.commit() || age >= cast.windup()) publish(center, aim);
            if (age < cast.windup()) return;
            if (!flight.chargeClear(aim) || delta.lengthSqr() < .01
                    || Vec3.directionFromRotation(boss.getXRot(), boss.yBodyRot).dot(delta.normalize()) < .98) {
                finish(now, Stop.OBSTRUCTED);
                return;
            }
            chargingFrom = center;
            rush = delta.normalize();
            rushLength = Math.min(Math.min(range(CHARGE), 42), delta.length() + 2);
        }
        double remaining = rushLength - center.subtract(chargingFrom).dot(rush);
        double speed = Math.min(profile.chargeSpeed(), .55 + (age - cast.windup()) * .24);
        Vec3 step = rush.scale(Math.min(speed, remaining));
        if (remaining <= .05 || !flight.free(step)) {
            finish(now, Stop.COMPLETE);
            return;
        }
        face(yaw(rush), pitch(rush));
        boss.setDeltaMovement(step);
        var box = boss.getBoundingBox();
        double half = box.getXsize() * .5 + .48;
        for (var e : level.getEntitiesOfClass(LivingEntity.class, box.expandTowards(step).inflate(.5), tactics::valid)) {
            AABB expanded = e.getBoundingBox().inflate(half, box.getYsize() * .5 + .18, half);
            if (!expanded.contains(center) && expanded.clip(center, center.add(step)).isEmpty()) continue;
            if (!flight.visible(center, e.getBoundingBox().getCenter()) || !hit.add(e.getUUID())) continue;
            chargingVictim = e;
            chargingHit = level.damageSources().mobAttack(boss);
            parried = false;
            var shield = e.getUseItem().getItem();
            boolean damaged;
            try {
                damaged = e.hurt(chargingHit, damage(CHARGE));
            } finally {
                chargingHit = null;
                chargingVictim = null;
            }
            if (damaged || parried)
                GuardianImpact.send(level, boss, cast.id(), GuardianImpact.Cue.WITHER_COLLISION, e.getBoundingBox().getCenter(), rush);
            if (parried) {
                if (e instanceof Player p) {
                    p.getCooldowns().addCooldown(shield, 40);
                    p.stopUsingItem();
                    level.broadcastEntityEvent(p, (byte) 30);
                }
                tactics.result(cast.id(), CHARGE, -1, false, false, now);
                tactics.resetCombo();
                schedule(CHARGE, now + STAGGER.witherDuration() + cast.cooldown());
                enter(STAGGER, now);
                locked = null;
                boss.setDeltaMovement(Vec3.ZERO);
                boss.playSound(ReincarnatedSounds.boss("stun"), 7.5F, 1);
                publish(center, e.position());
                return;
            }
            if (damaged) {
                landed = true;
                e.push(step.x, step.y, step.z);
                e.hurtMarked = true;
                e.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 1), boss);
            }
        }
    }

    private void lightning(ServerPlayer p, long now) {
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        Vec3 strike = action == LIGHTNING ? aim : p.position();
        if (!flight.visible(strike, strike.add(0, 4, 0))) return;
        bolt.moveTo(strike);
        bolt.setVisualOnly(true);
        if (!level.addFreshEntity(bolt)) return;
        GuardianImpact.send(level, boss, start, GuardianImpact.Cue.WITHER_LIGHTNING, strike, new Vec3(0, 1, 0));
        var area = new AABB(strike.add(-3, -3, -3), strike.add(3, 9, 3));
        float damage = damagePhase(phase) == 3 ? GuardianCombatConfig.LIGHTNING_FINALE.get().floatValue() : damage(LIGHTNING);
        for (var victim : level.getEntitiesOfClass(LivingEntity.class, area, tactics::valid)) {
            if (flight.visible(strike.add(0, .25, 0), victim.getEyePosition()))
                landed |= victim.hurt(level.damageSources().source(net.minecraft.world.damagesource.DamageTypes.LIGHTNING_BOLT, bolt, boss), damage);
        }
        if (!p.isFallFlying()) return;
        var item = p.getItemBySlot(EquipmentSlot.CHEST).getItem();
        p.stopFallFlying();
        if (p.getItemBySlot(EquipmentSlot.CHEST).isEmpty() || p.getCooldowns().isOnCooldown(item)) return;
        p.getCooldowns().addCooldown(item, GROUND_TICKS.get());
        grounded.put(p.getUUID(), new FlightLock(item, now + GROUND_TICKS.get()));
        GuardianAppearance.mark(p, true);
    }

    private void upkeep(long now) {
        if (!grounded.isEmpty()) grounded.entrySet().removeIf(entry -> {
            var p = level.getServer().getPlayerList().getPlayer(entry.getKey());
            var lock = entry.getValue();
            if (p != null && p.level() == level && p.isAlive() && now < lock.until && p.getCooldowns().isOnCooldown(lock.item))
                return false;
            unlock(p, lock);
            return true;
        });
    }

    void lifeSteal(LivingEntity attacker, LivingEntity victim, boolean ranged, float damage, long now) {
        if (!(damage > 0) || !Float.isFinite(damage) || !boss.isAlive()
                || !(victim instanceof ServerPlayer player) || !legion.canDrain(player)
                || (attacker != boss && !legion.tracks(attacker)) || boss.getHealth() >= boss.getMaxHealth()) return;
        float wanted = (float)(damage * WitherLegionRules.leech(attacker != boss, ranged));
        float gain = healing.use(now, boss.getMaxHealth(), Math.min(wanted, boss.getMaxHealth() - boss.getHealth()));
        if (gain <= 0) return;
        boss.heal(gain);
        healing.save(timers);
        if (now % 3 == 0) GuardianAppearance.pulse(boss, victim.getBoundingBox().getCenter(), false);
    }

    private void unlock(ServerPlayer p, FlightLock lock) {
        if (p != null && GuardianAppearance.marked(p)) {
            GuardianAppearance.mark(p, false);
            p.getCooldowns().removeCooldown(lock.item);
        }
    }

    void clear() {
        volley.clear();
        tactics.clear();
        legion.clear(WitherLegion.loading(boss));
        techniques.clear();
        GuardianAppearance.legion(boss, 0, 0, 0, 0);
        GuardianAppearance.clearPulses(boss);
        grounded.forEach((id, lock) -> unlock(level.getServer().getPlayerList().getPlayer(id), lock));
        grounded.clear();
        hit.clear();
        action = IDLE;
        cast = null;
        locked = null;
        boss.setTarget(null);
        boss.setDeltaMovement(Vec3.ZERO);
    }
}
