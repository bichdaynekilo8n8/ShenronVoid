package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.bich.shenron.world.fracture.GuardianAttack.*;

/** Coordinates the advanced attacks on the same cast clock as the original Wither actions. */
final class WitherTechniques {
    static final int MAX_APOCALYPSES = 2;
    private final WitherBoss boss;
    private final ServerLevel level;
    private final WitherFlight flight;
    private final WitherVolley volley;
    private final WitherTactics tactics;
    private final WitherLegion legion;
    private final CompoundTag state;
    private final Set<UUID> struck = new HashSet<>();
    private List<UUID> offering = List.of();
    private Vec3 center = Vec3.ZERO, bearing = Vec3.ZERO, dashEnd = Vec3.ZERO;
    private boolean landed;

    WitherTechniques(WitherBoss boss, WitherFlight flight, WitherVolley volley, WitherTactics tactics,
                     WitherLegion legion, CompoundTag state) {
        this.boss = boss;
        level = (ServerLevel) boss.level();
        this.flight = flight;
        this.volley = volley;
        this.tactics = tactics;
        this.legion = legion;
        this.state = state;
    }

    boolean available(GuardianAttack skill, WitherTactics.Contact target) {
        if (!(target.entity instanceof ServerPlayer p) || !legion.eligible(p)) return false;
        return switch (skill) {
            case NECROTIC_COMMAND -> legion.live() >= 2;
            case SOUL_REAPER -> legion.reapReady();
            case APOCALYPSE -> state.getInt("Apocalypses") < MAX_APOCALYPSES && canopy(target) && ground(target.last) != null;
            case DEATH_ZONE, SOUL_IMPLOSION -> ground(target.last) != null;
            case PHANTOM_RUSH -> flight.chargeClear(flight.chargeAim(target.last));
            case SKULL_CONSTELLATION -> volley.capacity();
            case TRIPLE_DEATH_RAY -> flight.visible(volley.muzzle(0), target.last);
            default -> false;
        };
    }

    boolean begin(WitherCast cast, WitherTactics.Contact target) {
        var skill = cast.skill();
        if (!available(skill, target)) return false;
        clear();
        center = target.last;
        bearing = target.last.subtract(boss.position()).multiply(1, 0, 1).normalize();
        if (bearing.lengthSqr() < .05) bearing = new Vec3(0, 0, 1);
        switch (skill) {
            case DEATH_ZONE, SOUL_IMPLOSION, APOCALYPSE -> {
                center = ground(target.last);
                if (center == null) return false;
                if (skill == APOCALYPSE) state.putInt("Apocalypses", state.getInt("Apocalypses") + 1);
            }
            case SOUL_REAPER -> {
                offering = legion.reaper(2 + (boss.getHealth() < boss.getMaxHealth() * .22F ? 2 : 1));
                if (offering.size() < 2) return false;
            }
            case PHANTOM_RUSH -> dashEnd = flight.chargeAim(target.last);
            default -> { }
        }
        boss.playSound(ReincarnatedSounds.boss(skill == PHANTOM_RUSH ? "charge" : skill == APOCALYPSE ? "barrage" : "possess"),
                skill == APOCALYPSE ? 3.3F : 1.8F, ReincarnatedSounds.pitch());
        return true;
    }

    boolean tick(WitherCast cast, WitherTactics.Contact target, int age, long now) {
        var skill = cast.skill();
        int elapsed = age - cast.windup();
        if (age >= cast.activeEnd()) return landed;
        switch (skill) {
            case TRIPLE_DEATH_RAY -> rays(cast, target, age, elapsed);
            case SKULL_CONSTELLATION -> constellation(cast, target, age, elapsed, now);
            case PHANTOM_RUSH -> rush(cast, elapsed);
            case APOCALYPSE -> apocalypse(cast, elapsed);
            case SOUL_IMPLOSION, DEATH_ZONE -> {
                double radius = skill == SOUL_IMPLOSION ? 5.4 : 4.5;
                if (age == 0 || elapsed == 0) publish(cast, volley.muzzle(0), center, (float)radius, cast.release());
                if (elapsed < 0 || elapsed % 22 != 0) break;
                if (elapsed == 0) impact(cast, center);
                if (skill == DEATH_ZONE) struck.clear();
                area(skill, center, center, radius, 3);
            }
            case SOUL_REAPER -> {
                if (elapsed == 0) {
                    int consumed = boss.getHealth() >= boss.getMaxHealth() ? 0 : legion.sacrifice(offering);
                    if (consumed > 0) {
                        boss.heal(WitherLegionRules.reaperHeal(boss.getMaxHealth(), consumed));
                        impact(cast, boss.getBoundingBox().getCenter());
                        landed = true;
                    }
                    offering = List.of();
                } else if (elapsed < 0 && age % 10 == 0) {
                    for (UUID id : offering) if (level.getEntity(id) instanceof LivingEntity mob && legion.owns(mob))
                        level.sendParticles(ModParticles.WITHER_ABSORB.get(), mob.getX(), mob.getY(.7), mob.getZ(), 3, .23, .3, .23, .03);
                }
            }
            case NECROTIC_COMMAND -> {
                if (elapsed < -4 && age % 4 == 0 && target.visible) publish(cast, volley.muzzle(0), target.last, 1.15F, cast.release());
                if (elapsed == 0) {
                    landed = legion.order(target.entity, now);
                    if (landed) impact(cast, target.entity.getBoundingBox().getCenter());
                }
            }
            default -> { }
        }
        return landed;
    }

    private void rays(WitherCast cast, WitherTactics.Contact target, int age, int elapsed) {
        int lane = elapsed < 0 ? 0 : Math.min(2, (elapsed + 7) / 10);
        if (age < cast.commit() && target.visible) center = target.predict(3);
        int head = lane;
        Vec3 source = volley.muzzle(head);
        Vec3 aim = center.add(-bearing.z * (lane == 1 ? 2.1 : lane == 2 ? -2.1 : 0), 0,
                bearing.x * (lane == 1 ? 2.1 : lane == 2 ? -2.1 : 0));
        volley.point(head, aim.subtract(source), (float)cast.profile().headTurn());
        source = volley.muzzle(head);
        Vec3 end = clipped(source, source.add(volley.direction(head).scale(GuardianCombatConfig.range(cast.skill()))));
        if (age % 3 == 0 || elapsed >= 0 && (elapsed % 10 == 0 || elapsed % 10 == 3))
            publish(cast, source, end, .75F, cast.release() + lane * 10L);
        if (elapsed < 0 || elapsed % 10 != 0) return;
        impact(cast, end);
        for (var victim : level.getEntitiesOfClass(ServerPlayer.class, new AABB(source, end).inflate(.9), legion::eligible)) {
            if (victim.getBoundingBox().inflate(.55).clip(source, end).isPresent()
                    && flight.visible(source, victim.getBoundingBox().getCenter())) strike(cast.skill(), victim);
        }
    }

    private void constellation(WitherCast cast, WitherTactics.Contact target, int age, int elapsed, long now) {
        if (age < cast.commit() && target.visible) center = target.predict(8);
        int lane = elapsed < 0 ? 0 : Math.min(2, elapsed / 8);
        for (int i = 0; i < 3; i++) volley.point(i, center.subtract(volley.muzzle(i)), (float)cast.profile().headTurn());
        if (age % 4 == 0 || elapsed == 0) publish(cast, volley.muzzle(lane), center, 1.2F, cast.release());
        if (elapsed >= 0 && elapsed % 8 == 0)
            landed |= volley.constellation(lane, target, center, cast.profile().phase(), now);
    }

    private void rush(WitherCast cast, int elapsed) {
        var source = boss.getBoundingBox().getCenter();
        var delta = dashEnd.subtract(source);
        if (elapsed <= 0) publish(cast, source, dashEnd, 1.4F, cast.release());
        if (elapsed < 0 || elapsed > 22 || delta.lengthSqr() < .4) return;
        var step = WitherFlight.limit(delta, Math.min(1.55, .55 + elapsed * .14));
        if (!flight.free(step)) return;
        boss.setDeltaMovement(step);
        if (elapsed % 3 == 0) publish(cast, source, dashEnd, 1.4F, cast.release());
        for (var target : level.getEntitiesOfClass(ServerPlayer.class,
                boss.getBoundingBox().expandTowards(step).inflate(.38), legion::eligible)) {
            if (target.getBoundingBox().inflate(.95).clip(source, source.add(step)).isPresent()
                    && flight.visible(source, target.getBoundingBox().getCenter())) strike(cast.skill(), target);
        }
    }

    private void apocalypse(WitherCast cast, int elapsed) {
        int wave = elapsed < 0 ? 0 : Math.min(2, (elapsed + 11) / 22);
        int shift = wave == 0 ? 0 : wave == 1 ? 7 : -7;
        Vec3 pad = wave == 0 ? center : ground(center.add(-bearing.z * shift, 1, bearing.x * shift));
        long impact = cast.release() + 22L * wave;
        if (pad == null) return;
        Vec3 sky = pad.add(0, 10, 0);
        if (elapsed == -11 || elapsed == 11 || elapsed == 33 || elapsed == 22 * wave || elapsed == -cast.windup())
            publish(cast, clipped(pad.add(0, .3, 0), sky), pad, 4.2F, impact);
        if (elapsed != 22 * wave || !flight.visible(pad.add(0, .3, 0), sky)) return;
        impact(cast, pad);
        area(cast.skill(), pad, sky, 4.2, 9);
    }

    private boolean canopy(WitherTactics.Contact target) {
        return flight.free(new Vec3(0, 3, 0)) && flight.visible(target.last, target.last.add(0, 9, 0))
                && sameSpace(target.last.add(0, 9, 0));
    }

    private Vec3 ground(Vec3 guess) {
        if (!flight.loaded(guess, guess.add(0, -8, 0)) || !sameSpace(guess)) return null;
        var result = flight.clip(guess.add(0, 1.5, 0), guess.add(0, -8, 0));
        if (result.getType() != HitResult.Type.BLOCK || result.getDirection() != net.minecraft.core.Direction.UP) return null;
        var point = result.getLocation().add(0, .07, 0);
        return sameSpace(point) && flight.visible(boss.getEyePosition(), point.add(0, .2, 0)) ? point : null;
    }

    private boolean sameSpace(Vec3 point) {
        var pos = BlockPos.containing(point);
        if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(pos) || !ChunkAvailability.hasChunk(level, pos)) return false;
        var domain = DomainBoundary.forEntity(boss);
        return DomainBoundary.at(level, pos) == domain && (domain == null || domain.fighting());
    }

    private Vec3 clipped(Vec3 from, Vec3 requested) {
        var delta = requested.subtract(from);
        Vec3 last = from;
        int pieces = Math.max(1, Mth.ceil(delta.length() / 1.25));
        for (int i = 1; i <= pieces; i++) {
            var next = from.add(delta.scale(i / (double)pieces));
            if (!sameSpace(next)) break;
            last = next;
        }
        return flight.clip(from, last).getLocation();
    }

    private void area(GuardianAttack skill, Vec3 at, Vec3 origin, double radius, double ceiling) {
        var box = new AABB(at.x - radius, at.y - .35, at.z - radius, at.x + radius, at.y + ceiling, at.z + radius);
        for (var victim : level.getEntitiesOfClass(ServerPlayer.class, box, legion::eligible)) {
            if (victim.position().subtract(at).horizontalDistanceSqr() <= radius * radius
                    && flight.visible(origin.add(0, .12, 0), victim.getBoundingBox().getCenter())) {
                if (strike(skill, victim) && skill == SOUL_IMPLOSION) {
                    var pull = WitherFlight.limit(at.subtract(victim.position()).scale(.22), .72);
                    victim.push(pull.x, .1, pull.z);
                    victim.hurtMarked = true;
                }
            }
        }
    }

    private boolean strike(GuardianAttack skill, ServerPlayer victim) {
        if (!struck.add(victim.getUUID())) return false;
        boolean result = victim.hurt(level.damageSources().indirectMagic(boss, boss), GuardianCombatConfig.damage(skill));
        if (result) {
            landed = true;
            victim.addEffect(new MobEffectInstance(MobEffects.WITHER, skill == DEATH_ZONE ? 45 : 80), boss);
        }
        return result;
    }

    void initial(WitherCast cast) {
        var skill = cast.skill();
        if (skill == PHANTOM_RUSH) publish(cast, boss.getBoundingBox().getCenter(), dashEnd, 1.4F, cast.release());
        else if (skill == DEATH_ZONE || skill == SOUL_IMPLOSION || skill == APOCALYPSE)
            publish(cast, volley.muzzle(0), center, skill == SOUL_IMPLOSION ? 5.4F : 4.5F, cast.release());
        else publish(cast, volley.muzzle(0), center, 1.2F, cast.release());
    }

    private void publish(WitherCast cast, Vec3 from, Vec3 to, float radius, long due) {
        GuardianAppearance.combat(boss, new GuardianAppearance.Combat(cast.skill(), cast.profile().phase(), cast.start(),
                from, to, radius, due, cast.windup()));
    }

    private void impact(WitherCast cast, Vec3 at) {
        GuardianImpact.send(level, boss, cast.id(), GuardianImpact.Cue.WITHER_TECHNIQUE, at, new Vec3(0, 1, 0));
        level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y, at.z, 5, .5, .4, .5, .045);
        boss.playSound(ReincarnatedSounds.boss("projectile_explosion"), 2, .88F);
    }

    void clear() {
        struck.clear();
        offering = List.of();
        landed = false;
    }
}
