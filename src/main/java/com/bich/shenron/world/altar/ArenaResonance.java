package com.bich.shenron.world.altar;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Transient, read-only observer of native skill callbacks. The arena lease owns every cue. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ArenaResonance {
    static final int MAX_CASTS = 24;
    private static final int MAX_TIME = 1000;
    private static final int SYNC_INTERVAL = 20;
    private static final int CHARGE_LEASE = 32;
    private static final double VIEW_RANGE = 144;
    private static final Map<ServerLevel, LinkedHashMap<ArenaResonancePacket.Key, Cast>> LEVELS = new WeakHashMap<>();

    private ArenaResonance() { }

    private record Cast(UUID owner, ArenaResonancePacket cue, long keepUntil, boolean finished, int simultaneous) { }

    public static void begin(LivingEntity caster, ArenaResonanceProfile profile, Vec3 focus) {
        if (profile == null || !(caster.level() instanceof ServerLevel level)) return;
        UUID owner = AltarEncounter.owner(caster);
        var root = root(level, owner);
        if (root == null || !playing(root) || !AltarEncounter.activeFor(caster, owner)
                || !AltarEncounter.affects(caster, caster) || !caster.isAlive()) return;
        int layout = AltarEncounter.layout(caster);
        Vec3 origin = caster.position();
        var key = new ArenaResonancePacket.Key(caster.getUUID(), profile.ordinal());
        var casts = LEVELS.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
        var previous = casts.remove(key);
        if (previous != null) publish(level, removed(previous.cue));
        if (casts.size() == MAX_CASTS) {
            var first = casts.pollFirstEntry();
            publish(level, removed(first.getValue().cue));
        }
        long now = level.getGameTime();
        var cue = new ArenaResonancePacket(key.caster(), key.skill(), layout, phase(root.getCombatPhase()), now, -1,
                now + MAX_TIME, origin, validPoint(level, focus) ? focus : origin);
        casts.put(key, new Cast(owner, cue, now + MAX_TIME, false, 0));
        publish(level, cue);
    }

    public static void instant(LivingEntity caster, ArenaResonanceProfile profile, Vec3 point) {
        begin(caster, profile, point);
        impact(caster, profile, point);
        finish(caster, profile, true, 0);
    }

    public static void aim(LivingEntity caster, ArenaResonanceProfile profile, Vec3 focus) {
        if (!(caster.level() instanceof ServerLevel level)) return;
        var cast = find(level, caster, profile);
        if (cast == null || cast.cue.impact() >= 0 || !validPoint(level, focus)
                || focus.distanceToSqr(cast.cue.focus()) < .25) return;
        var cue = cast.cue;
        replace(level, cast, new ArenaResonancePacket(cue.caster(), cue.skill(), cue.layout(), cue.phase(),
                cue.started(), -1, cue.expires(), cue.origin(), focus));
    }

    public static void impact(LivingEntity caster, ArenaResonanceProfile profile, Vec3 point) {
        impact(caster, profile, point, null, 1);
    }

    public static void clusterImpact(LivingEntity caster, ArenaResonanceProfile profile, Vec3 point) {
        impact(caster, profile, point, null, 3);
    }

    private static void impact(LivingEntity caster, ArenaResonanceProfile profile, Vec3 point,
                               Vec3 origin, int simultaneousLimit) {
        if (!(caster.level() instanceof ServerLevel level)) return;
        if (caster instanceof ShenronBossEntity boss && profile != null && point != null
                && Double.isFinite(point.lengthSqr()) && ChunkAvailability.hasChunk(level, BlockPos.containing(point)))
            boss.advanceCombatCue(profile.name(), com.bich.shenron.combat.ShenronCombatCue.Stage.IMPACT, point);
        var cast = find(level, caster, profile);
        if (cast == null || !validPoint(level, point) || !valid(level, cast)) return;
        var cue = cast.cue;
        long now = level.getGameTime();
        long interval = now - cue.impact();
        if (cue.impact() >= 0 && (interval > 0 && interval < 3
                || interval == 0 && cast.simultaneous >= simultaneousLimit
                || point.distanceToSqr(cue.focus()) < .25 && interval < 12)) return;
        var snapshot = new ArenaResonancePacket(cue.caster(), cue.skill(), cue.layout(), cue.phase(),
                cue.started(), now, now + profile.recovery, origin == null ? cue.origin() : origin, point);
        int count = interval == 0 ? cast.simultaneous + 1 : 1;
        LEVELS.get(level).put(cue.key(), new Cast(cast.owner, snapshot,
                Math.max(cast.keepUntil, snapshot.expires()), cast.finished, count));
        publish(level, snapshot);
    }

    public static void beam(LivingEntity caster, ArenaResonanceProfile profile, Vec3 start, Vec3 end) {
        if (!(caster.level() instanceof ServerLevel level) || find(level, caster, profile) == null
                || !Double.isFinite(end.distanceToSqr(start))) return;
        if (validPoint(level, end)) {
            impact(caster, profile, end, start, 1);
            return;
        }
        int samples = Math.min(128, Math.max(1, (int) Math.ceil(start.distanceTo(end) * 2)));
        Vec3 last = start;
        for (int i = 1; i <= samples; i++) {
            Vec3 next = start.lerp(end, (double) i / samples);
            if (!validPoint(level, next)) break;
            last = next;
        }
        impact(caster, profile, last, start, 1);
    }

    public static void finish(LivingEntity caster, ArenaResonanceProfile profile, boolean completed, int flightTicks) {
        if (!(caster.level() instanceof ServerLevel level)) return;
        if (caster instanceof ShenronBossEntity boss && profile != null)
            boss.advanceCombatCue(profile.name(), completed ? com.bich.shenron.combat.ShenronCombatCue.Stage.AFTERMATH
                    : com.bich.shenron.combat.ShenronCombatCue.Stage.CLEANUP, null);
        var cast = find(level, caster, profile);
        if (cast == null || cast.finished) return;
        var cue = cast.cue;
        if (completed && (cue.impact() >= 0 || flightTicks > 0)) {
            long expiry = Math.max(cue.impact() >= 0 ? cue.expires() : 0, level.getGameTime() + flightTicks);
            var snapshot = cue.impact() >= 0 ? cue : new ArenaResonancePacket(cue.caster(), cue.skill(),
                    cue.layout(), cue.phase(), cue.started(), -1,
                    level.getGameTime() + Math.min(8, flightTicks), cue.origin(), cue.focus());
            LEVELS.get(level).put(cue.key(), new Cast(cast.owner, snapshot, expiry, true, cast.simultaneous));
            if (snapshot != cue) publish(level, snapshot);
        } else {
            LEVELS.get(level).remove(cue.key());
            publish(level, removed(cue));
        }
    }

    private static Cast find(ServerLevel level, LivingEntity caster, ArenaResonanceProfile profile) {
        if (profile == null) return null;
        var casts = LEVELS.get(level);
        return casts == null ? null : casts.get(new ArenaResonancePacket.Key(caster.getUUID(), profile.ordinal()));
    }

    private static boolean validPoint(ServerLevel level, Vec3 point) {
        if (point == null || !Double.isFinite(point.lengthSqr())) return false;
        BlockPos pos = BlockPos.containing(point);
        return ChunkAvailability.hasChunk(level, pos) && AltarEncounter.contains(level, pos);
    }

    private static void replace(ServerLevel level, Cast cast, ArenaResonancePacket cue) {
        LEVELS.get(level).put(cue.key(), new Cast(cast.owner, cue, Math.max(cast.keepUntil, cue.expires()),
                cast.finished, cast.simultaneous));
        publish(level, cue);
    }

    private static ShenronBossEntity root(ServerLevel level, UUID owner) {
        return owner != null && level.getEntity(owner) instanceof ShenronBossEntity boss ? boss : null;
    }

    static int phase(int nativePhase) {
        return nativePhase == 0 ? 1 : nativePhase;
    }

    private static boolean playing(ShenronBossEntity boss) {
        return boss.isAlive() && !boss.isAwakening() && !boss.isCovenantSummoning()
                && !boss.isDeathCharging() && !boss.isDeathCinematic() && !boss.isDeathLanding()
                && !boss.isPhaseFourSummoning();
    }

    private static boolean valid(ServerLevel level, Cast cast) {
        var cue = cast.cue;
        var root = root(level, cast.owner);
        if (root == null || !playing(root) || phase(root.getCombatPhase()) != cue.phase()) return false;
        return level.getEntity(cue.caster()) instanceof LivingEntity actor && actor.isAlive()
                && !(actor instanceof LindverEntity lindver && lindver.isPhaseFourFarewell())
                && AltarEncounter.activeFor(actor, cast.owner) && AltarEncounter.affects(actor, actor)
                && validPoint(level, cue.focus());
    }

    private static ArenaResonancePacket removed(ArenaResonancePacket cue) {
        return new ArenaResonancePacket(cue.caster(), cue.skill(), cue.layout(), cue.phase(), cue.started(),
                cue.impact(), -1, cue.origin(), cue.focus());
    }

    private static void publish(ServerLevel level, ArenaResonancePacket cue) {
        var snapshot = snapshot(level, cue);
        for (var player : level.players()) {
            if (canReceive(player) && (cue.expires() < 0 || inRange(player, cue.layout())))
                PacketDistributor.sendToPlayer(player, snapshot);
        }
    }

    private static ArenaResonancePacket snapshot(ServerLevel level, ArenaResonancePacket cue) {
        long renewed = level.getGameTime() + CHARGE_LEASE;
        if (cue.impact() >= 0 || cue.expires() <= renewed) return cue;
        return new ArenaResonancePacket(cue.caster(), cue.skill(), cue.layout(), cue.phase(), cue.started(),
                cue.impact(), renewed, cue.origin(), cue.focus());
    }

    private static boolean inRange(ServerPlayer player, int layout) {
        return ArenaBoundary.visibleFrom(layout, player.position(), VIEW_RANGE);
    }

    private static boolean canReceive(ServerPlayer player) {
        return player.connection != null && NetworkRegistry.hasChannel(player.connection, ArenaResonancePacket.TYPE.id());
    }

    private static void sync(ServerPlayer player) {
        var casts = LEVELS.get(player.serverLevel());
        if (casts == null || !canReceive(player)) return;
        long now = player.serverLevel().getGameTime();
        for (var cast : casts.values()) {
            if (cast.cue.expires() > now && inRange(player, cast.cue.layout()) && valid(player.serverLevel(), cast)) {
                PacketDistributor.sendToPlayer(player, snapshot(player.serverLevel(), cast.cue));
            }
        }
    }

    @SubscribeEvent
    public static void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var casts = LEVELS.get(level);
        if (casts == null) return;
        long now = level.getGameTime();
        for (var cast : List.copyOf(casts.values())) {
            var cue = cast.cue;
            if (!valid(level, cast)) {
                casts.remove(cue.key());
                publish(level, removed(cue));
            } else if (cast.keepUntil <= now) {
                casts.remove(cue.key());
            } else if (cue.expires() > now && now % SYNC_INTERVAL == 0) {
                publish(level, cue);
            }
        }
        if (casts.isEmpty()) LEVELS.remove(level);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var casts = LEVELS.get(level);
        if (casts == null) return;
        var id = event.getEntity().getUUID();
        casts.values().removeIf(cast -> {
            if (!cast.owner.equals(id) && !cast.cue.caster().equals(id)) return false;
            publish(level, removed(cast.cue));
            return true;
        });
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
}
