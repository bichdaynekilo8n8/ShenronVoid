package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.RangedAttackMob;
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
    private final Map<UUID, Possession> servants = new HashMap<>();

    private enum Role {MELEE, RANGED, FLANK, GUARD, BLOCK}

    private record Possession(Mob mob, LivingEntity previous, long until, Role role) {
    }

    private record FlightLock(net.minecraft.world.item.Item item, long until) {
    }

    private final Map<UUID, FlightLock> grounded = new HashMap<>();

    private GuardianAttack action = IDLE;
    private Pattern pattern = Pattern.DIRECT;
    private long start, recoverUntil, decisionAt, scanAt, nextHit, lastBeam, lostSince = -1;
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
    private Mob recruit;
    private int remaining;
    private long nextSummon;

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
        upkeep(c != null && c.visible ? target : null, now);
        if (now % 40 == 0) tactics.repelBystanders(recruit);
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
            if (c.visible && enabled(POSSESSION) && now >= ready[POSSESSION.ordinal()] && now >= scanAt) {
                recruit = findRecruit(target, now);
                scanAt = now + (recruit == null ? 30 : profile.decision());
            }
            var skill = tactics.choose(c, phase, now, ready, recruit != null && canRecruit(recruit, now)
                    && servants.size() < minions(), volley.capacity());
            if (skill != IDLE) begin(skill, target, now);
            if (action != POSSESSION) recruit = null;
        }
        int age = (int) (now - start);
        if (c != null && action != LASER && action != CHARGE && action != STAGGER && action != PHASE) {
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
                case POSSESSION -> summon(target, now);
                default -> throw new IllegalStateException("Unexpected Wither action " + action);
            }
        }
        volley.sync(now);
        if (GuardianAppearance.combat(boss).phase() != phase) publish(boss.position(), boss.position());
        if (DEBUG.get() && now % 20 == 0) ShenronMod.LOGGER.info(
                "Wither {} phase={} state={} action={} target={} score={} los={} velocity={} blocked={} skulls={} ready={}",
                boss.getId(), phase, tactics.state, action, target == null ? 0 : target.getId(), c == null ? 0 : c.score, c != null && c.visible,
                boss.getDeltaMovement(), flight.stuck(), volley.count(), Arrays.toString(ready));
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
                || !enabled(skill) || skill == CHARGE && phase < 2) return;
        var contact = tactics.remember(target, now);
        if (!contact.visible || boss.position().distanceTo(contact.last) > range(skill)) return;
        if (skill == POSSESSION) {
            remaining = waveSize(phase, minions() - servants.size());
            if (remaining == 0) return;
            if (recruit == null || !canRecruit(recruit, now)) recruit = findRecruit(target, now);
            if (recruit == null) return;
        }
        locked = contact;
        hit.clear();
        lostSince = -1;
        nextHit = now;
        landed = false;
        pattern = tactics.pattern(locked, skill, phase, now);
        dangerous = skill == SKULLS && !locked.healing && phase != 3 && boss.getRandom().nextDouble() < .33 / (1 + 3 * locked.reflections);
        enter(skill, now);
        tactics.started(cast.id(), skill, now);
        if (skill == SKULLS || skill == BARRAGE) volley.begin(cast);
        if (skill == POSSESSION) nextSummon = cast.release();
        aim = skill == POSSESSION ? recruit.position() : locked.last;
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
        publish(volley.muzzle(0), aim);
    }

    private void finish(long now, Stop reason) {
        if (action == CHARGE) boss.setDeltaMovement(Vec3.ZERO);
        if (action == POSSESSION) {
            recruit = null;
            remaining = 0;
        }
        boolean interrupted = reason != Stop.COMPLETE;
        if (action != PHASE && action != STAGGER) {
            if (!interrupted) tactics.completed(cast.id(), action, pattern, cast.profile().phase(), now);
            if (action == BARRAGE || action == SKULLS) {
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
                (float) range(action), action == POSSESSION ? nextSummon : cast == null || cast.windup() == 0 ? -1 : cast.release()));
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

    private void summon(LivingEntity target, long now) {
        brake();
        if (recruit == null) {
            tactics.state = State.RECOVERY;
            if (now >= nextSummon + POSSESSION.recovery) finish(now, Stop.COMPLETE);
            return;
        }
        if (recruit.isAddedToLevel() && now % 4 == 0 && canRecruit(recruit, now) && aim.distanceToSqr(recruit.position()) > .04) {
            aim = recruit.position();
            publish(boss.getEyePosition(), aim);
        }
        volley.point(0, aim.add(0, 1, 0).subtract(volley.muzzle(0)), (float)cast.profile().headTurn());
        if (now < nextSummon) return;

        // Validate the location again after the warning. Never move a spawn under a player.
        boolean released = possess(recruit, target, now);
        landed |= released;
        remaining--;
        recruit = remaining > 0 && locked.visible ? findRecruit(target, now) : null;
        if (recruit != null) {
            nextSummon = now + SUMMON_INTERVAL;
            aim = recruit.position();
            publish(boss.getEyePosition(), aim);
        } else if (released) {
            nextSummon = now;
            publish(boss.getEyePosition(), aim);
        } else finish(now, landed ? Stop.COMPLETE : Stop.OBSTRUCTED);
    }

    private void upkeep(LivingEntity target, long now) {
        if (!grounded.isEmpty()) grounded.entrySet().removeIf(entry -> {
            var p = level.getServer().getPlayerList().getPlayer(entry.getKey());
            var lock = entry.getValue();
            if (p != null && p.level() == level && p.isAlive() && now < lock.until && p.getCooldowns().isOnCooldown(lock.item))
                return false;
            unlock(p, lock);
            return true;
        });
        if (servants.isEmpty() || now % 10 != 0) return;
        servants.values().removeIf(s -> {
            var mob = s.mob;
            if (mob.isRemoved() || !mob.isAlive() || mob.level() != level || now >= s.until
                    || !enabled(POSSESSION) || minions() == 0 || mob.distanceToSqr(boss) > 96 * 96) {
                release(s, true);
                return true;
            }
            var aggressor = boss.getLastHurtByMob();
            LivingEntity order = aggressor instanceof ServerPlayer && tactics.valid(aggressor)
                    && boss.tickCount - boss.getLastHurtByMobTimestamp() < 80
                    && flight.visible(boss.getEyePosition(), aggressor.getEyePosition()) ? aggressor : target;
            if (mob.getTarget() != order) mob.setTarget(order);
            if (now % 20 == 0) {
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 22, 0, true, false));
                if (order == null) {
                    if (mob.distanceToSqr(boss) > 12 * 12 && flight.loaded(mob.position(), boss.position()))
                        mob.getNavigation().moveTo(boss.getX(), mob.getY(), boss.getZ(), 1.1);
                    return false;
                }
                Vec3 delta = boss.position().subtract(order.position()).multiply(1, 0, 1).normalize();
                Vec3 goal = switch (s.role) {
                    case MELEE -> order.position();
                    case RANGED -> order.position().add(delta.scale(10));
                    case FLANK -> order.position().add(-delta.z * 4, 0, delta.x * 4);
                    case GUARD -> order.position().add(delta.scale(Math.min(8, boss.distanceTo(order) * .6)));
                    case BLOCK -> order.position().add(WitherFlight.limit(order.getDeltaMovement().scale(9), 4));
                };
                if (mob.distanceToSqr(goal) > 6 && mob.distanceToSqr(order) > 5 && mob.distanceToSqr(goal) < 48 * 48
                        && flight.loaded(mob.position(), goal))
                    mob.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.15);
            }
            return false;
        });
    }

    private boolean canRecruit(Mob mob, long now) {
        return mob.isAlive() && mob.level() == level && !mob.isRemoved() && mob.getType().is(EntityTypeTags.UNDEAD)
                && !(mob instanceof WitherBoss) && !mob.getType().is(WitherTactics.IMMUNE)
                && GuardianAppearance.started(mob) < 0 && !mob.isAlliedTo(boss) && !mob.isNoAi() && !mob.isPassenger() && !GuardianAppearance.marked(mob)
                && mob.getPersistentData().getLong("ShenronPossessionImmune") <= now
                && mob.distanceTo(boss) <= range(POSSESSION) && flight.visible(boss.getEyePosition(), mob.getEyePosition());
    }

    private Mob findRecruit(LivingEntity target, long now) {
        if (target == null || servants.size() >= minions()) return null;
        for (var mob : level.getEntitiesOfClass(Mob.class, boss.getBoundingBox().inflate(range(POSSESSION)),
                m -> m != target && !m.getPersistentData().hasUUID(GuardianCombat.OWNER)
                        && m.distanceToSqr(target) < 40 * 40 && canRecruit(m, now)))
            return mob;
        return DomainRules.throneHost(boss, target);
    }

    private boolean possess(Mob mob, LivingEntity target, long now) {
        if (!enabled(POSSESSION) || !tactics.valid(target) || servants.size() >= minions() || !canRecruit(mob, now))
            return false;
        if (!mob.isAddedToLevel() && !DomainRules.bindHost(mob)) return false;
        Role role = mob instanceof RangedAttackMob && mob.getType() != EntityType.WITHER_SKELETON
                ? Role.RANGED : switch (servants.size() % 4) {
            case 0 -> Role.MELEE;
            case 1 -> Role.FLANK;
            case 2 -> Role.GUARD;
            default -> Role.BLOCK;
        };
        long until = now + 600 + boss.getRandom().nextInt(1801);
        servants.put(mob.getUUID(), new Possession(mob, mob.getTarget(), until, role));
        mob.getPersistentData().putLong("ShenronPossessionImmune", until + 1200);
        GuardianAppearance.heartbeat(mob);
        GuardianAppearance.mark(mob, true);
        mob.getNavigation().stop();
        mob.setTarget(target);
        mob.lookAt(target, 180, 60);
        mob.playSound(ReincarnatedSounds.boss("possess"), 1.5f, ReincarnatedSounds.pitch());
        return true;
    }

    private void release(Possession s, boolean expired) {
        Mob mob = s.mob;
        GuardianAppearance.mark(mob, false);
        if (expired && mob.isAlive() && !mob.isRemoved() && mob.level() == level) {
            mob.playSound(ReincarnatedSounds.get("entity.possessed.unpossess"), 1, ReincarnatedSounds.pitch());
            level.sendParticles(ParticleTypes.SCULK_SOUL, mob.getX(), mob.getY(.5), mob.getZ(), 8, .3, .45, .3, .05);
        }
        if (DomainRules.releaseHost(boss, mob)) return;
        mob.getPersistentData().putLong("ShenronPossessionImmune", level.getGameTime() + 1200);
        if (!mob.isAlive() || mob.isRemoved() || mob.level() != level) return;
        mob.getNavigation().stop();
        mob.setTarget(s.previous != null && s.previous.isAlive() && s.previous.level() == level ? s.previous : null);
        if (expired) {
            mob.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200));
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 2, false, false));
        }
    }

    void lifeSteal(LivingEntity attacker, LivingEntity victim, float damage, long now) {
        if (!(damage > 0) || !Float.isFinite(damage) || !boss.isAlive() || victim instanceof WitherBoss
                || boss.isAlliedTo(victim) || attacker.isAlliedTo(victim)
                || victim instanceof Mob && GuardianAppearance.marked(victim) || victim.level() != level
                || attacker != boss && !servants.containsKey(attacker.getUUID()) || boss.getHealth() >= boss.getMaxHealth())
            return;
        boss.heal(Math.min(boss.getMaxHealth() - boss.getHealth(), (float) (damage * steal())));
        GuardianAppearance.pulse(boss, victim.getBoundingBox().getCenter(), false);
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
        servants.values().forEach(s -> release(s, false));
        servants.clear();
        GuardianAppearance.clearPulses(boss);
        grounded.forEach((id, lock) -> unlock(level.getServer().getPlayerList().getPlayer(id), lock));
        grounded.clear();
        hit.clear();
        recruit = null;
        remaining = 0;
        action = IDLE;
        cast = null;
        locked = null;
        boss.setTarget(null);
        boss.setDeltaMovement(Vec3.ZERO);
    }
}
