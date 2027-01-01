package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.fracture.abyssal.WRConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipBlockStateContext;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.VanillaGameEvent;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.world.fracture.AbyssalProfile.Signal;

/** Only sounds, close scent, damage and echo returns enter combat memory. */
final class AbyssalSenses {
    private final Warden boss;
    private final ServerLevel level;
    final LinkedHashMap<UUID, AbyssalProfile> memory = new LinkedHashMap<>();
    private long budgetTick = -1;
    private int rays, cursor;
    private long nextLoss = Long.MAX_VALUE;
    private final Alerts alerts = new Alerts();

    // Re-evaluation only. The executor still owns locks and cooldowns.
    static final class Alerts {
        private long pending = Long.MIN_VALUE, consumed = Long.MIN_VALUE;

        void raise(long now) { pending = now; }

        boolean consume(long now) {
            if (pending == Long.MIN_VALUE || now < pending || consumed == now) return false;
            pending = Long.MIN_VALUE;
            consumed = now;
            return true;
        }
    }

    boolean consumeAlert(long now) {
        if (now >= nextLoss) {
            long previous = nextLoss;
            nextLoss = Long.MAX_VALUE;
            for (var contact : memory.values()) {
                long deadline = contact.heard + 29;
                if (deadline > now) nextLoss = Math.min(nextLoss, deadline);
                else if (deadline >= previous) alerts.raise(now);
            }
        }
        return alerts.consume(now);
    }
    Vec3 diversion;
    long diversionUntil;

    AbyssalSenses(Warden boss) {
        this.boss = boss;
        this.level = (ServerLevel) boss.level();
    }

    boolean valid(Player p) {
        return p != null && p.level() == level && p.isAlive() && !p.isRemoved() && !p.isCreative()
                && !p.isSpectator() && p.distanceToSqr(boss) <= 4096
                && DomainBoundary.forEntity(p) == DomainBoundary.forEntity(boss);
    }

    Player resolve(AbyssalProfile p) {
        return p != null && level.getEntity(p.id) instanceof Player player && valid(player) ? player : null;
    }

    private boolean budget(long now) {
        if (now != budgetTick) { budgetTick = now; rays = 0; }
        return rays++ < 12;
    }

    private AbyssalProfile sample(Player p, Vec3 point, double power, long now, boolean echo, boolean warp,
                                  boolean indirect) {
        if (!valid(p) || !budget(now)) return null;
        Vec3 from = boss.getEyePosition(), to = point.add(0, 1, 0);
        if (!AbyssalTerrain.loaded(level, new AABB(from, to).inflate(.001))) return null;
        boolean blocked = !AbyssalTerrain.clear(boss, from, to);
        if (blocked && level.isBlockInLine(new ClipBlockStateContext(from, to,
                state -> state.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS))).getType() == HitResult.Type.BLOCK) return null;
        double distance = boss.position().distanceTo(point);
        double strength = echo ? 1 : Math.min(1, power * (blocked ? .52 : 1) / (6 + distance));
        if (strength < .33) return null;
        blocked |= indirect;
        if (blocked) {
            // No pose or velocity from covered sounds, block interactions or teleport origins.
            point = new Vec3(Math.floor(point.x / 2) * 2 + 1, Math.floor(point.y), Math.floor(point.z / 2) * 2 + 1);
            strength = Math.min(.55, strength);
        }
        var profile = memory.get(p.getUUID());
        if (profile == null) {
            if (memory.size() >= 32) {
                AbyssalProfile oldest = null;
                for (var candidate : memory.values())
                    if (oldest == null || candidate.heard < oldest.heard) oldest = candidate;
                memory.remove(oldest.id);
            }
            profile = new AbyssalProfile(p.getUUID(), now);
            memory.put(profile.id, profile);
        }
        boolean changed = profile.observe(now, point, boss.position(), strength, blocked, !blocked && p.onGround(),
                !blocked && (p.isFallFlying() || p.getAbilities().flying), !blocked && p.isBlocking(), warp);
        nextLoss = Math.min(nextLoss, now + 29);
        if (changed || echo) alerts.raise(now);
        return profile;
    }

    void event(VanillaGameEvent event, long now) {
        var kind = event.getVanillaEvent();
        var pos = event.getEventPosition();
        if (!Double.isFinite(pos.lengthSqr()) || pos.distanceToSqr(boss.position()) > 4096) return;
        var state = event.getContext().affectedState();
        if (state != null && state.is(BlockTags.DAMPENS_VIBRATIONS)) return;
        if (kind == GameEvent.PROJECTILE_LAND) {
            if (pos.distanceToSqr(boss.position()) <= 576 && now >= diversionUntil - 20
                    && (!(event.getCause() instanceof Projectile shot) || shot.getOwner() != boss)) {
                if (!budget(now) || !AbyssalTerrain.clear(boss, boss.getEyePosition(), pos.add(0, .15, 0))) return;
                diversion = pos;
                diversionUntil = now + 36;
                alerts.raise(now);
            }
            return;
        }
        if (event.getCause() instanceof Projectile && kind != GameEvent.PROJECTILE_SHOOT) return;
        var actor = event.getCause() instanceof Projectile shot ? shot.getOwner() : event.getCause();
        if (!(actor instanceof Player p) || !valid(p)) return;
        boolean step = kind == GameEvent.STEP || kind == GameEvent.SWIM || kind == GameEvent.FLAP;
        boolean shot = kind == GameEvent.PROJECTILE_SHOOT;
        boolean warp = kind == GameEvent.TELEPORT;
        boolean food = kind == GameEvent.EAT || kind == GameEvent.DRINK;
        double power;
        if (step) {
            if (p.isSteppingCarefully() || muffled(pos)) return;
            power = p.isSprinting() ? 22 : 12;
        } else if (shot || warp || kind == GameEvent.ELYTRA_GLIDE) power = 28;
        else if (kind == GameEvent.BLOCK_DESTROY || kind == GameEvent.BLOCK_PLACE
                || kind == GameEvent.HIT_GROUND || kind == GameEvent.SPLASH) power = 19;
        else if (food || kind == GameEvent.ENTITY_ACTION || kind == GameEvent.ENTITY_DAMAGE) power = 14;
        else return;
        // The event origin is evidence. Owner coordinates may have changed since launch/teleport.
        boolean indirect = warp || kind == GameEvent.BLOCK_DESTROY || kind == GameEvent.BLOCK_PLACE;
        var profile = sample(p, shot ? pos.subtract(0, 1.4, 0) : pos, power, now, false, warp, indirect);
        if (profile == null) return;
        profile.vibration = now;
        if (food && profile.signal(Signal.HEAL, now)) profile.healing += .45;
        if (shot && profile.signal(Signal.RANGED, now)) profile.shots += .55;
        if (kind == GameEvent.BLOCK_PLACE && pos.y > boss.getY() + 2) profile.pillar += .6;
        if (shot || food || warp || !step && power >= 19) alerts.raise(now);
    }

    private boolean muffled(Vec3 at) {
        var floor = BlockPos.containing(at.x, at.y - .2, at.z);
        return !ChunkAvailability.hasChunk(level, floor) || level.getBlockState(floor).is(BlockTags.DAMPENS_VIBRATIONS);
    }

    void scent(long now) {
        int lifetime = WRConfig.memoryTicks.get();
        var entries = memory.values().iterator();
        while (entries.hasNext()) {
            var profile = entries.next();
            if (now - profile.heard > lifetime || resolve(profile) == null) {
                entries.remove();
                alerts.raise(now);
            } else profile.decay(now);
        }
        var local = level.getEntitiesOfClass(Player.class, boss.getBoundingBox().inflate(12), this::valid);
        int size = local.size();
        for (int i = 0; i < Math.min(8, size); i++) {
            var p = local.get(Math.floorMod(cursor++, size));
            double range = p.isSteppingCarefully() ? 3.5 : 10;
            if (p.distanceToSqr(boss) > range * range) continue;
            sample(p, p.position(), p.isSteppingCarefully() ? 6 : 15, now, false, false, false);
        }
    }

    void jump(Player p, long now) {
        if (!valid(p) || p.distanceToSqr(boss) >= 900 || p.isSteppingCarefully() || muffled(p.position())) return;
        var profile = sample(p, p.position(), 14, now, false, false, false);
        if (profile != null) {
            profile.vibration = now;
            if (profile.signal(Signal.JUMP, now)) alerts.raise(now);
        }
    }

    AbyssalProfile echo(Player p, long now) {
        var profile = valid(p) ? sample(p,p.position(),1,now,true,false,false) : null;
        if (profile != null) profile.vibration = now;
        return profile;
    }

    void hurt(Player p, float damage, boolean shot, long now, long recovery) {
        if (!valid(p) || !(damage > 0)) return;
        alerts.raise(now);
        // A projectile hit identifies its source but cannot locate the shooter again.
        var profile = !shot && p.distanceToSqr(boss) <= 81
                ? sample(p, p.position(), 52, now, false, false, false) : null;
        if (profile == null) profile = memory.get(p.getUUID());
        if (profile != null) profile.attack(now, damage, shot, profile.last.distanceTo(boss.position()), recovery);
    }

    void support(Player p, boolean aid, long now) {
        var profile = memory.get(p.getUUID());
        if (profile == null || profile.obstructed || now - profile.heard > 16 || !valid(p)) return;
        profile.decay(now);
        if (aid) profile.threat = Math.min(160, profile.threat + 7);
        else if (profile.signal(Signal.HEAL, now)) profile.healing += .65;
        alerts.raise(now);
    }

    AbyssalProfile select(AbyssalProfile current, long now, long holdUntil) {
        AbyssalProfile best = null;
        double bestScore = -Double.MAX_VALUE;
        for (var p : memory.values()) {
            p.decay(now);
            if (p.confidence < .13 || now - p.heard > 100 || resolve(p) == null) continue;
            double score = p.score(boss.position(), now);
            if (best == null || outranks(p, score, best, bestScore, now)) { best = p; bestScore = score; }
        }
        if (best != null && current != null && current != best && memory.get(current.id) == current
                && current.confidence >= .13 && now - current.heard <= 100 && resolve(current) != null
                && current.fresh(now) == best.fresh(now)
                && !switchTarget(current.score(boss.position(), now), bestScore, now, holdUntil)) return current;
        return best;
    }

    // A stale high-threat memory can guide a search, but must not hide an actionable contact.
    static boolean outranks(AbyssalProfile rival, double score, AbyssalProfile incumbent, double best, long now) {
        boolean fresh = rival.fresh(now);
        return fresh != incumbent.fresh(now) ? fresh : score > best;
    }

    static boolean switchTarget(double incumbent, double rival, long now, long holdUntil) {
        return now >= holdUntil && rival > incumbent + Math.max(7, incumbent * .15);
    }
}
