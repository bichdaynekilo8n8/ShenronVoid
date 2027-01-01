package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import java.util.*;

import static com.bich.shenron.world.fracture.GuardianAttack.*;
import static com.bich.shenron.world.fracture.GuardianCombatConfig.*;
import static com.bich.shenron.world.fracture.WitherTactics.*;

final class WitherVolley {
    // Counters are touched only on each server's tick thread, never by the client renderer.
    private static final Map<MinecraftServer, int[]> COUNTERS = Collections.synchronizedMap(new WeakHashMap<>());
    static final String BOMB = "ShenronBarrage";
    private final int[] total;
    private final WitherBoss boss;
    private final ServerLevel level;
    private final WitherFlight flight;
    private final WitherTactics tactics;
    private final Map<WitherSkull, WitherSalvo.Shot> missiles = new IdentityHashMap<>();
    private final java.util.Set<net.minecraft.world.entity.projectile.Projectile> servantShots =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private final Head[] heads = {new Head(), new Head(), new Head()};
    private final Deque<HealCheck> checks = new ArrayDeque<>();
    private static final String PHASE_KEY = "ShenronSkullPhase";
    private static final String[] READY = {"", "ShenronLeftHeadReady", "ShenronRightHeadReady"};
    private long sent = -10, nextSide, sideId;
    private WitherCast cast;
    private WitherSalvo active;
    private HealCheck pendingHeal;

    // A hit during item use counts as an interrupt only if consumption actually stops early.
    private record Consumption(LivingEntity victim, Item item) {}
    private record HealCheck(WitherSalvo.Shot shot, long tick, List<Consumption> users) {}

    static final class Head {
        float yaw, pitch;
        long ready, flash, reconsider, fireAt;
        Contact target;
        Vec3 locked;

        Vec3 dir() { return Vec3.directionFromRotation(pitch, yaw); }

        void point(Vec3 d, double rate) {
            if (d.lengthSqr() < 1e-6) return;
            yaw = Mth.approachDegrees(yaw, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float)rate);
            pitch = Mth.approachDegrees(pitch, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())), (float)rate);
        }

        boolean aligned(Vec3 d) {
            return d.lengthSqr() > 1e-6 && d.normalize().dot(dir()) >= .998;
        }

        void lock(Vec3 aim, long due) {
            if (locked == null) {
                locked = aim;
                fireAt = due;
            }
        }
    }

    WitherVolley(WitherBoss boss, WitherFlight flight, WitherTactics tactics) {
        this.boss = boss;
        this.level = (ServerLevel) boss.level();
        this.flight = flight;
        this.tactics = tactics;
        total = COUNTERS.computeIfAbsent(level.getServer(), k -> new int[1]);
        long now = level.getGameTime();
        for (int i = 0; i < heads.length; i++) {
            heads[i].yaw = boss.yBodyRot;
            if (i > 0) heads[i].ready = Math.clamp(boss.getPersistentData().getLong(READY[i]), now, now + 200);
        }
    }

    void begin(WitherCast cast) {
        this.cast = cast;
        active = new WitherSalvo(cast.id(), cast.skill(), cast.profile().phase());
        for (Head head : heads) head.locked = null;
    }

    void finish(long now, boolean interrupted) {
        if (active != null) {
            active.seal(interrupted);
            report(active, now);
            active = null;
            cast = null;
        }
        for (Head head : heads) head.locked = null;
    }

    int count() { return missiles.size() + servantShots.size(); }

    boolean capacity() {
        return count() < LOCAL_CAP.get() && total[0] < WORLD_CAP.get();
    }

    boolean launchServant(net.minecraft.world.entity.projectile.AbstractArrow shot) {
        if (!capacity()) return false;
        shot.getPersistentData().putUUID(GuardianCombat.OWNER, boss.getUUID());
        shot.getPersistentData().putBoolean(WitherLegion.ARROW, true);
        if (!level.addFreshEntity(shot)) return false;
        servantShots.add(shot);
        total[0]++;
        return true;
    }

    void servantImpact(ProjectileImpactEvent event) {
        var projectile = event.getProjectile();
        event.setCanceled(true);
        if (servantShots.remove(projectile)) {
            total[0]--;
            if (projectile instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow
                    && arrow.getOwner() instanceof net.minecraft.world.entity.Mob mob && mob.isAlive()
                    && event.getRayTraceResult() instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity target
                    && WitherLegion.validTarget(mob, target)) {
                target.hurt(level.damageSources().arrow(arrow, mob), (float)arrow.getBaseDamage() * 1.55F);
            }
        }
        projectile.discard();
    }

    boolean constellation(int slot, Contact target, Vec3 aim, int phase, long now) {
        point(slot, aim.subtract(muzzle(slot)), (float) WitherPhaseProfile.of(phase).headTurn());
        return fire(slot, target, aim, false, active, now);
    }

    // AbstractHurtingProjectile starts at 0.1, then (speed + accelerationPower) * inertia.
    static int travelTicks(double distance, boolean blue) {
        double speed = .1, inertia = blue ? .89 : .95;
        int ticks = 0;
        while (distance > 0 && ticks < 80) {
            distance -= speed;
            speed = (speed + .1) * inertia;
            ticks++;
        }
        return ticks;
    }

    Vec3 muzzle(int slot) {
        var h = heads[slot];
        return WitherSockets.muzzle(boss.position(), boss.yBodyRot, slot, h.yaw, h.pitch);
    }

    Vec3 direction(int slot) { return heads[slot].dir(); }

    void point(int slot, Vec3 d, float rate) { heads[slot].point(d, rate); }

    void sync(long now) {
        while (!checks.isEmpty() && checks.peek().tick < now) {
            var check = checks.remove();
            if (now == check.tick + 1) for (var use : check.users) {
                var e = use.victim;
                if (e.isAlive() && !e.isRemoved() && e.level() == level
                        && (!e.isUsingItem() || e.getUseItem().getItem() != use.item)
                        && check.shot.stoppedHealing(e.getUUID()) && e == boss.getTarget()) break;
            }
            report(check.shot.settle(), now);
        }
        boolean fired = false;
        long sample = 0;
        for (int i = 0; i < 3; i++) {
            var h = heads[i];
            fired |= h.flash == now + 3;
            sample |= GuardianAppearance.Heads.bits(h.yaw, h.pitch, h.flash > now) << (18 * i);
        }
        if (fired || now - sent >= 3) {
            GuardianAppearance.heads(boss, sample);
            sent = now;
        }
    }

    private Contact select(int slot, Contact main, WitherPhaseProfile profile, long now) {
        Head h = heads[slot];
        if (h.locked != null && h.fireAt < now) h.locked = null;
        if (slot == 0) h.target = main;
        else if (main == null || h.target == null || !tactics.valid(h.target.entity)
                || h.locked == null && (now >= h.reconsider || tactics.urgent(now))) {
            h.locked = null;
            h.target = tactics.side(main, slot, heads[3 - slot].target);
            h.reconsider = now + profile.decision();
            int id = h.target == null ? 0 : h.target.entity.getId();
            if (boss.getAlternativeTarget(slot) != id) boss.setAlternativeTarget(slot, id);
        }
        Contact c = h.target;
        if (c != null && tactics.valid(c.entity)) {
            if (now - c.sampled >= 2 || h.locked != null && h.fireAt == now) c.observe(boss, flight, now);
            if (c.visible) return c;
        }
        h.locked = null;
        h.yaw = Mth.approachDegrees(h.yaw, boss.yBodyRot, 8);
        h.pitch = Mth.approachDegrees(h.pitch, 0, 6);
        return null;
    }

    boolean track(Contact main, int phase, boolean blue, Pattern pattern, long now, boolean sides, boolean center) {
        var profile = cast == null ? WitherPhaseProfile.of(phase) : cast.profile();
        boolean fired = trackHead(0, main, profile, blue, pattern, now, center, false);
        for (int slot = 1; slot < 3; slot++)
            trackHead(slot, main, profile, false, pattern, now, sides, false);
        return fired;
    }

    void sides(Contact main, int phase, long now) {
        var profile = WitherPhaseProfile.of(phase);
        for (int slot = 1; slot < 3; slot++)
            trackHead(slot, main, profile, false, Pattern.STAGGERED, now, enabled(SKULLS), true);
    }

    private boolean trackHead(int slot, Contact main, WitherPhaseProfile profile, boolean blue, Pattern pattern,
                              long now, boolean fire, boolean supporting) {
        Head h = heads[slot];
        boolean center = slot == 0;
        if (!center && !fire) h.locked = null;
        Contact c = select(slot, main, profile, now);
        if (c == null) return false;
        Vec3 at = muzzle(slot);
        double distance = at.distanceTo(c.last);
        if (h.locked == null) {
            boolean casting = active != null && active.skill == SKULLS;
            int wait = center ? (casting ? Math.clamp(cast.release() - now, 0, cast.windup() - cast.commit()) : 0)
                    : slot == 1 && c.healing ? 1 : 3;
            double lead = travelTicks(distance, blue) + wait;
            Vec3 aim = c.predict(lead);
            // Left leads an evasive target. Right closes the escape lane or takes the far side of a shield.
            if (!center && !c.healing) {
                Vec3 lateral = aim.subtract(at).cross(new Vec3(0, 1, 0)).normalize();
                double width = pattern == Pattern.CROSSFIRE || c.shield > 4 ? 1.25 : .28;
                if (slot == 2 && c.fleeing) aim = aim.add(c.velocity.scale(2));
                if (c == main) aim = aim.add(lateral.scale(((slot == 1 ? width : -width) + .45 * c.dodge)
                        * Math.min(1, distance / 10)));
            }
            boolean canLock = center ? casting && now == cast.start() + cast.commit()
                    : fire && now + wait >= h.ready && now + wait >= nextSide && (!casting || now + wait + 5 < cast.release())
                    && distance <= range(SKULLS) && capacity();
            if (canLock) h.lock(flight.visible(at, aim) ? aim : c.last, now + wait);
            if (h.locked == null) {
                h.point(aim.subtract(at), profile.headTurn());
                return false;
            }
        }
        h.point(h.locked.subtract(at), profile.headTurn());
        if (!fire || now != h.fireAt || now < h.ready || distance > range(SKULLS)
                || !center && now < nextSide || !capacity()) return false;
        var batch = center ? active : new WitherSalvo(--sideId, SKULLS, profile.phase());
        boolean fired = fire(slot, c, h.locked, blue, batch, now);
        h.locked = null;
        if (!fired) return false;
        boss.playSound(ReincarnatedSounds.boss("shoot"), 10, ReincarnatedSounds.pitch());
        if (center) {
            h.ready = now + cast.cooldown();
            nextSide = Math.max(nextSide, now + 5);
        } else {
            batch.seal(false);
            h.ready = now + profile.sideCooldown();
            boss.getPersistentData().putLong(READY[slot], h.ready);
            nextSide = now + (supporting ? profile.sideCooldown() / 2 : pattern == Pattern.BURST ? 6 : 10);
        }
        return true;
    }

    // tick is relative to cast.release(). Each head commits to its own next shot.
    void barrage(Contact main, Pattern pattern, int tick, long now) {
        if (cast == null || cast.skill() != BARRAGE) return;
        for (int slot = 0; slot < 3; slot++) {
            Head h = heads[slot];
            Contact c = select(slot, main, cast.profile(), now);
            if (c == null) continue;
            int wait = Math.floorMod(2 * slot - tick, 6);
            Vec3 at = muzzle(slot);
            if (h.locked == null) {
                int due = tick + wait;
                Vec3 predicted = c.predict(travelTicks(at.distanceTo(c.last), false) + wait);
                double angle = due * 1.2;
                Vec3 aim = switch (pattern) {
                    case SWEEP -> predicted.add(predicted.subtract(at).cross(new Vec3(0, 1, 0)).normalize()
                            .scale(4 * Math.sin(due * .18)));
                    case RING -> predicted.add(3 * Math.cos(angle), 0, 3 * Math.sin(angle));
                    case INTERCEPT -> predicted.add(c.velocity.scale(3));
                    default -> predicted.add(Math.cos(angle), 0, Math.sin(angle));
                };
                if (due < 0 || wait > 2 || wait == 0 || due >= BARRAGE.execution) {
                    h.point(aim.subtract(at), cast.profile().headTurn());
                    continue;
                }
                Vec3 floor = aim.add(0, -4, 0);
                if (!flight.loaded(aim, floor)) continue;
                var land = flight.clip(aim, floor);
                if (land.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK)
                    aim = land.getLocation().add(0, .15, 0);
                h.lock(aim, now + wait);
            }
            h.point(h.locked.subtract(at), cast.profile().headTurn());
            if (h.fireAt != now) continue;
            if (at.distanceTo(c.last) <= range(BARRAGE)) fire(slot, c, h.locked, false, active, now);
            h.locked = null;
        }
    }

    private boolean fire(int slot, Contact c, Vec3 aim, boolean blue, WitherSalvo batch, long now) {
        Vec3 at = muzzle(slot), dir = aim.subtract(at);
        if (!capacity() || batch == null || !heads[slot].aligned(dir) || !flight.visible(boss.getEyePosition(), at)
                || !flight.visible(at, c.last) || !flight.visible(at, aim)) return false;
        var skull = new WitherSkull(level, boss, dir.normalize());
        skull.setPos(at);
        skull.setDangerous(blue);
        var data = skull.getPersistentData();
        data.putUUID(GuardianCombat.OWNER, boss.getUUID());
        data.putInt(PHASE_KEY, batch.phase);
        if (batch.skill == SKULL_CONSTELLATION) data.putBoolean("WitherConstellation", true);
        if (batch.skill == BARRAGE) {
            data.putBoolean(BOMB, true);
            GuardianAppearance.barrageSkull(skull, true);
        }
        GuardianAppearance.mark(skull, true);
        if (blue) GuardianAppearance.reflectable(skull, true);
        var box = skull.getBoundingBox();
        if (!ChunkAvailability.hasChunks(level, net.minecraft.core.BlockPos.containing(box.minX, box.minY, box.minZ),
                net.minecraft.core.BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                || !level.noCollision(skull, box) || !level.addFreshEntity(skull)) return false;
        missiles.put(skull, batch.launch());
        total[0]++;
        heads[slot].flash = now + 3;
        GuardianAppearance.witherShot(boss, slot, blue);
        return true;
    }

    static int shotPhase(WitherSkull skull, int fallback) {
        int phase = skull.getPersistentData().getInt(PHASE_KEY);
        return phase >= 1 && phase <= 3 ? phase : fallback;
    }

    private void report(WitherSalvo salvo, long now) {
        if (salvo.takeResult())
            tactics.result(salvo.id, salvo.skill, salvo.quality(), salvo.successful(),
                    salvo.interruptedHeal(), now, salvo.victim());
    }

    private void reflection(WitherSkull skull, WitherSalvo.Shot shot, long now) {
        if (skull.getOwner() instanceof Player player && GuardianCombat.reflected(skull, boss) && shot.reflect())
            tactics.reflected(player, now);
    }

    void prune() {
        long now = level.getGameTime();
        for (var it = missiles.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            WitherSkull s = entry.getKey();
            reflection(s, entry.getValue(), now);
            if (!s.isRemoved() && s.tickCount <= 200 && s.distanceToSqr(boss) <= 192 * 192
                    && ChunkAvailability.hasChunk(level, s.blockPosition())) continue;
            report(entry.getValue().settle(), now);
            it.remove();
            total[0]--;
            if (!s.isRemoved()) s.discard();
        }
        servantShots.removeIf(shot -> {
            if (!shot.isRemoved() && shot.tickCount <= 65 && ChunkAvailability.hasChunk(level, shot.blockPosition()) && shot.getOwner() != null) return false;
            if (!shot.isRemoved()) shot.discard();
            total[0]--;
            return true;
        });
    }

    void before(WitherSkull skull, LivingEntity victim) {
        var shot = missiles.get(skull);
        if (shot == null || !victim.isUsingItem() || victim.getUseItemRemainingTicks() <= 2) return;
        var use = victim.getUseItem().getUseAnimation();
        if (use != UseAnim.EAT && use != UseAnim.DRINK) return;
        if (pendingHeal == null) pendingHeal = new HealCheck(shot, level.getGameTime(), new ArrayList<>(2));
        if (pendingHeal.shot == shot && pendingHeal.users.size() < 16)
            pendingHeal.users.add(new Consumption(victim, victim.getUseItem().getItem()));
    }

    void applied(WitherSkull skull, LivingEntity victim, float damage) {
        var shot = missiles.get(skull);
        if (shot == null || skull.getOwner() != boss || victim == boss) return;
        var data = skull.getPersistentData();
        boolean direct = data.hasUUID("GuardianDirectHit") && victim.getUUID().equals(data.getUUID("GuardianDirectHit"));
        shot.applied(victim.getUUID(), damage, direct);
    }

    void impact(ProjectileImpactEvent event, WitherSkull skull) {
        event.setCanceled(true);
        var shot = missiles.get(skull);
        if (shot == null) {
            skull.discard();
            return;
        }
        var other = event.getRayTraceResult() instanceof EntityHitResult result ? result.getEntity() : null;
        if (other instanceof WitherSkull || skull.getOwner() == boss && other == boss) return;
        if (other != null && WitherLegion.tagged(other)) {
            if (missiles.remove(skull) != null) total[0]--;
            report(shot.settle(), level.getGameTime());
            skull.discard();
            return;
        }
        long now = level.getGameTime();
        reflection(skull, shot, now);
        // Damage hooks are synchronous, including all splash victims. Keep the shot registered through explode().
        try {
            Vec3 p = event.getRayTraceResult().getLocation();
            boolean blue = skull.isDangerous();
            var data = skull.getPersistentData();
            if (other instanceof LivingEntity e && (skull.getOwner() == boss ? tactics.valid(e)
                    : e == boss && skull.getOwner() instanceof Player)) {
                float amount = e == boss ? REFLECT_DAMAGE.get().floatValue()
                        : data.getBoolean(BOMB) ? damage(BARRAGE) : data.getBoolean("WitherConstellation") ? damage(SKULL_CONSTELLATION)
                        : blue ? BLUE_DAMAGE.get().floatValue() : damage(SKULLS);
                data.putUUID("GuardianDirectHit", e.getUUID());
                if (amount > 0 && e.hurt(level.damageSources().witherSkull(skull, skull.getOwner()), amount))
                    e.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 1), skull.getOwner());
            }
            GuardianAppearance.pulse(boss, p, true);
            GuardianImpact.send(level, boss, shot.castId(),
                    data.getBoolean(BOMB) ? GuardianImpact.Cue.WITHER_BARRAGE : GuardianImpact.Cue.WITHER_SKULL,
                    p, skull.getDeltaMovement().normalize());
            skull.playSound(ReincarnatedSounds.boss("projectile_explosion"), 15,
                    .9f + .1f * (float) java.util.concurrent.ThreadLocalRandom.current().nextGaussian());
            boolean domain = DomainBoundary.forEntity(boss) != null;
            boolean ignite = (blue || boss.getRandom().nextBoolean()) && EventHooks.canEntityGrief(level, boss);
            level.explode(skull, p.x, p.y, p.z, blue ? 5 : 2, ignite && !domain,
                    domain ? Level.ExplosionInteraction.NONE : Level.ExplosionInteraction.MOB);
            if (ignite && event.getRayTraceResult() instanceof net.minecraft.world.phys.BlockHitResult block)
                DomainRules.ignite(boss, block.getBlockPos().relative(block.getDirection()));
        } finally {
            if (missiles.remove(skull) != null) {
                total[0]--;
                if (pendingHeal != null && pendingHeal.shot == shot) {
                    checks.add(pendingHeal);
                    pendingHeal = null;
                } else report(shot.settle(), now);
            }
            skull.discard();
        }
    }

    void clear() {
        total[0] -= count();
        missiles.keySet().forEach(WitherSkull::discard);
        missiles.clear();
        servantShots.forEach(net.minecraft.world.entity.projectile.Projectile::discard);
        servantShots.clear();
        checks.clear();
        pendingHeal = null;
        cast = null;
        active = null;
        GuardianAppearance.heads(boss, -1);
        for (int i = 0; i < 3; i++) boss.setAlternativeTarget(i, 0);
    }
}
