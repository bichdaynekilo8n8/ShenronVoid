package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class UnknownRealmMusic {
    private static final Map<ServerLevel, Runtime> LEVELS = new WeakHashMap<>();

    // Keep one soundtrack when commands create multiple real encounters. A second
    // boss never interrupts the current one while it remains alive in the realm.
    private static final class Runtime {
        final Map<UUID, Session> encounters = new LinkedHashMap<>();
        ShenronMusicPacket sent;
        long sentAt;
    }

    private record Completed(ShenronMusicPacket snapshot, long until) {}
    private static final Map<ServerLevel, Map<UUID, ShenronBossEntity>> LOCAL_DEATHS = new java.util.WeakHashMap<>();
    private static final Map<ServerLevel, Map<UUID, Completed>> AFTERGLOWS = new java.util.WeakHashMap<>();

    private static final class Session {
        final ShenronBossEntity boss;
        ChunkPos ticket;

        Session(ShenronBossEntity boss) {
            this.boss = boss;
        }

        void keepLoaded(ServerLevel level) {
            // Altar-bound Shenron already has a moving encounter ticket.
            if (AltarEncounter.bound(boss)) return;
            ChunkPos chunk = boss.chunkPosition();
            if (chunk.equals(ticket)) return;
            AltarEncounter.addEncounterTicket(level, chunk, boss.getUUID());
            release(level);
            ticket = chunk;
        }

        void release(ServerLevel level) {
            if (ticket == null) return;
            AltarEncounter.removeEncounterTicket(level, ticket, boss.getUUID());
            ticket = null;
        }
    }

    private UnknownRealmMusic() { }

    public static boolean latched(ServerLevel level, UUID id) {
        Runtime runtime = LEVELS.get(level);
        return runtime != null && runtime.encounters.containsKey(id);
    }

    public static void start(ServerLevel level, ShenronBossEntity boss) {
        if (!level.dimension().equals(UnknownRealm.KEY) || boss.level() != level || !boss.isAlive()
                || boss.isShadowClone() || boss.isPhase5Mirror() || boss.isCovenantSummoning()) return;
        var runtime = LEVELS.computeIfAbsent(level, ignored -> new Runtime());
        runtime.encounters.computeIfAbsent(boss.getUUID(), ignored -> new Session(boss)).keepLoaded(level);
    }

    private static ShenronBossEntity primary(Runtime runtime) {
        for (var session : runtime.encounters.values()) if (session.boss.isLastCovenant()) return session.boss;
        return runtime.encounters.values().iterator().next().boss;
    }

    public static void finishDeath(ServerLevel level, ShenronBossEntity boss, ShenronMusicPacket completed) {
        AFTERGLOWS.computeIfAbsent(level, ignored -> new java.util.LinkedHashMap<>()).put(
                completed.bossId(), new Completed(completed, level.getGameTime() + ShenronDeathCinematic.AFTERGLOW));
        var locals = LOCAL_DEATHS.get(level);
        if (locals != null) locals.remove(completed.bossId());
        if (!level.dimension().equals(UnknownRealm.KEY)) {
            sendLocalDeath(level, completed);
            return;
        }
        Runtime runtime = LEVELS.get(level);
        if (runtime != null && runtime.encounters.containsKey(boss.getUUID()) && primary(runtime) == boss)
            broadcast(level, completed);
    }

    public static void updateLocalDeath(ServerLevel level, ShenronBossEntity boss) {
        if (!level.dimension().equals(UnknownRealm.KEY) && boss.isLastCovenant()) {
            LOCAL_DEATHS.computeIfAbsent(level, ignored -> new java.util.LinkedHashMap<>()).put(boss.getUUID(), boss);
            sendLocalDeath(level, ShenronMusicPacket.sample(boss));
        }
    }

    private static void sendLocalDeath(ServerLevel level, ShenronMusicPacket packet) {
        for (ServerPlayer player : level.players()) {
            if (nearDeath(player, packet)) send(player, packet);
        }
    }

    private static boolean nearDeath(ServerPlayer player, ShenronMusicPacket packet) {
        var scene = packet.deathScene();
        return player.distanceToSqr(scene.origin()) <= 112 * 112 || scene.departure() != null
                && packet.elapsed() < ShenronDeathCinematic.RECALL_ARRIVE
                && player.distanceToSqr(scene.departure()) <= 112 * 112;
    }

    private static void tickLocalDeath(ServerLevel level) {
        var locals = LOCAL_DEATHS.get(level);
        if (locals != null) {
            locals.entrySet().removeIf(entry -> {
                var boss = entry.getValue();
                if (!boss.isRemoved() && boss.isLastCovenant()) return false;
                broadcast(level, new ShenronMusicPacket(entry.getKey(), 0, ShenronMusicPacket.Cue.COMBAT, 0, 0));
                return true;
            });
            if (locals.isEmpty()) LOCAL_DEATHS.remove(level);
        }
        var completed = AFTERGLOWS.get(level);
        if (completed != null) {
            completed.values().removeIf(ending -> level.getGameTime() >= ending.until);
            if (completed.isEmpty()) AFTERGLOWS.remove(level);
        }
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        tickLocalDeath(level);
        Runtime runtime = LEVELS.get(level);
        if (runtime == null) return;
        runtime.encounters.values().removeIf(session -> {
            if (session.boss.isAlive() && level.getEntity(session.boss.getUUID()) == session.boss) {
                session.keepLoaded(level);
                return false;
            }
            session.release(level);
            return true;
        });
        if (runtime.encounters.isEmpty()) {
            if (runtime.sent != null) broadcast(level, new ShenronMusicPacket(runtime.sent.bossId(), 0,
                    ShenronMusicPacket.Cue.COMBAT, 0, 0));
            LEVELS.remove(level);
            return;
        }
        var snapshot = ShenronMusicPacket.sample(primary(runtime));
        long now = level.getGameTime();
        if (snapshot.shouldSend(runtime.sent, now - runtime.sentAt)) {
            runtime.sent = snapshot;
            runtime.sentAt = now;
            broadcast(level, snapshot);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        LOCAL_DEATHS.remove(level);
        AFTERGLOWS.remove(level);
        Runtime runtime = LEVELS.remove(level);
        if (runtime != null) runtime.encounters.values().forEach(session -> session.release(level));
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { sync(event); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { sync(event); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) { sync(event); }

    private static void sync(PlayerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var level = player.serverLevel();
        Runtime runtime = LEVELS.get(level);
        if (runtime != null && !runtime.encounters.isEmpty()) send(player, ShenronMusicPacket.sample(primary(runtime)));
        var locals = LOCAL_DEATHS.get(level);
        if (locals != null) for (var boss : locals.values()) {
            if (boss.isRemoved() || !boss.isLastCovenant()) continue;
            var packet = ShenronMusicPacket.sample(boss);
            if (nearDeath(player, packet)) send(player, packet);
        }
        var endings = AFTERGLOWS.get(level);
        if (endings != null) for (var ending : endings.values())
            if (level.getGameTime() < ending.until && nearDeath(player, ending.snapshot)) send(player, ending.snapshot);
    }

    private static void broadcast(ServerLevel level, ShenronMusicPacket packet) {
        for (ServerPlayer player : level.players()) send(player, packet);
    }

    private static void send(ServerPlayer player, ShenronMusicPacket packet) {
        if (player.connection != null && player.connection.getConnection().channel() != null
                && NetworkRegistry.hasChannel(player.connection, ShenronMusicPacket.TYPE.id()))
            PacketDistributor.sendToPlayer(player, packet);
    }
}
