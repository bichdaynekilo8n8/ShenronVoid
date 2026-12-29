package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** A persisted reservation owns the only encounter until the native Phase 1 takes over. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class AltarCovenant {
    private static final int LOAD_GRACE = 100;
    private static final BlockPos CORE = BlockPos.containing(AltarEncounter.anchor());
    private static final ChunkPos CORE_CHUNK = new ChunkPos(CORE);
    private static final TicketType<UUID> TICKET = TicketType.create("shenron_covenant", UUID::compareTo);
    private static final Map<ServerLevel, Runtime> ACTIVE = new WeakHashMap<>();

    public record Ritual(UUID id, long start, UUID player, float yaw) { }

    public enum Result {
        STARTED("started"), BUSY("busy"), BLOCKED("blocked"), WRONG_REALM("wrong_realm");

        private final String key;
        Result(String key) { this.key = key; }
        public Component message() { return Component.translatable("message.shenronvoid.covenant." + key); }
    }

    private static final class Runtime {
        final Ritual ritual;
        final int altarLayout;
        final Set<ServerPlayer> watchers = new HashSet<>();
        long lastAge = -1;

        Runtime(Ritual ritual, int altarLayout) {
            this.ritual = ritual;
            this.altarLayout = altarLayout;
        }

        CovenantPacket packet(boolean present) {
            return new CovenantPacket(ritual.id, ritual.start, altarLayout, present);
        }
    }

    private AltarCovenant() { }

    public static boolean canChannel(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !player.serverLevel().dimension().equals(UnknownRealm.KEY)) return false;
        if (AltarSigil.aimsAtCage(player, ShenronSummoningCageEntity.atAltar(player.level())))
            return true;
        var hit = player.pick(player.blockInteractionRange(), 1, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                && AltarEncounter.core(player.serverLevel(), block.getBlockPos());
    }

    public static boolean reserved(ServerLevel level) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return false;
        var data = ShatteredAltarData.get(level);
        return data.covenant() != null || data.encounter() != null;
    }

    public static Result begin(ServerLevel level, ServerPlayer summoner, float yaw) {
        return begin(level, summoner == null ? null : summoner.getUUID(), yaw, null);
    }

    static Result begin(ServerLevel level, UUID summoner, float yaw, UUID sigil) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return Result.WRONG_REALM;
        UnknownRealm.initialize(level);
        var data = ShatteredAltarData.get(level);
        if (reserved(level)) return Result.BUSY;
        var socket = data.sigil();
        if (socket != null && (sigil == null || !socket.id().equals(sigil)
                || socket.stage() != AltarSigil.StoredStage.SHATTERING)) return Result.BUSY;
        if (socket == null && sigil != null) return Result.BLOCKED;
        if (!AltarEncounter.covenantCoreClear(level)) return Result.BLOCKED;
        var ritual = new Ritual(sigil == null ? UUID.randomUUID() : sigil, level.getGameTime(), summoner, yaw);
        data.covenant(ritual);
        ShenronSummoningCageEntity.hideForEncounter(level);
        install(level, ritual);
        return Result.STARTED;
    }

    static boolean tick(ServerLevel level) {
        var data = ShatteredAltarData.get(level);
        var ritual = data.covenant();
        if (ritual == null) return false;
        if (data.encounter() != null && !data.encounter().equals(ritual.id)) {
            cancel(level);
            return false;
        }
        Runtime runtime = install(level, ritual);
        long age = Math.max(0, level.getGameTime() - ritual.start);
        syncWatchers(level, runtime);
        if (age <= CovenantTimeline.END && age > runtime.lastAge) {
            beat(level, runtime.altarLayout, (int) age);
            runtime.lastAge = age;
        }
        if (age < CovenantTimeline.EMERGE) return true;

        ServerPlayer focus = focus(level, ritual);
        var found = level.getEntity(ritual.id);
        ShenronBossEntity boss = found instanceof ShenronBossEntity shenron ? shenron : null;
        if (boss == null && level.areEntitiesLoaded(CORE_CHUNK.toLong())) {
            boss = AltarEncounter.spawnCovenant(level, ritual, yaw(ritual, focus));
            if (boss == null) {
                cancel(level);
                if (focus != null) focus.displayClientMessage(Result.BLOCKED.message(), true);
                return false;
            }
        }
        if (boss == null) {
            if (age >= CovenantTimeline.END + LOAD_GRACE) cancel(level);
            return true;
        }
        if (focus != null && age >= CovenantTimeline.LOOK)
            boss.faceCovenant(Mth.approachDegrees(boss.getYRot(), yaw(ritual, focus), 8F));
        if (age < CovenantTimeline.END) return true;
        if (!AltarEncounter.covenantCoreClear(level)) {
            cancel(level);
            if (focus != null) focus.displayClientMessage(Result.BLOCKED.message(), true);
            return false;
        }
        // Acquire the normal encounter ticket before dropping the ritual ticket.
        data.covenant(null);
        level.playSound(null, CORE, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 3.4F, .73F);
        level.playSound(null, CORE, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 1.6F, .82F);
        boss.releaseCovenant(focus);
        AltarSigil.cinematicFinished(level, ritual.id, true);
        return false;
    }

    static void releaseFinished(ServerLevel level) {
        if (ShatteredAltarData.get(level).covenant() == null) release(level, true);
    }

    public static boolean cancel(ServerLevel level) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return false;
        var data = ShatteredAltarData.get(level);
        var ritual = data.covenant();
        if (ritual == null) return false;
        data.covenant(null);
        AltarEncounter.cancelCovenant(level, ritual.id);
        AltarSigil.cinematicFinished(level, ritual.id, false);
        release(level, true);
        return true;
    }

    public static boolean protects(ServerPlayer player) {
        return player.level().dimension().equals(UnknownRealm.KEY)
                && ShatteredAltarData.get(player.serverLevel()).covenant() != null
                && AltarEncounter.contains(player.serverLevel(), player.blockPosition())
                && player.distanceToSqr(AltarEncounter.anchor()) <= 48 * 48;
    }

    private static ServerPlayer focus(ServerLevel level, Ritual ritual) {
        var player = ritual.player == null ? null : level.getPlayerByUUID(ritual.player);
        return player instanceof ServerPlayer serverPlayer && serverPlayer.isAlive() && !serverPlayer.isSpectator()
                && AltarEncounter.contains(level, serverPlayer.blockPosition()) ? serverPlayer : null;
    }

    private static float yaw(Ritual ritual, ServerPlayer focus) {
        if (focus == null) return ritual.yaw;
        var offset = focus.position().subtract(AltarEncounter.anchor());
        return offset.horizontalDistanceSqr() > .01 ? (float) Math.toDegrees(Math.atan2(-offset.x, offset.z)) : ritual.yaw;
    }

    private static Runtime install(ServerLevel level, Ritual ritual) {
        var runtime = ACTIVE.get(level);
        if (runtime != null && runtime.ritual.equals(ritual)) return runtime;
        release(level, true);
        level.getChunkSource().addRegionTicket(TICKET, CORE_CHUNK, 2, ritual.id, true);
        runtime = new Runtime(ritual, ShatteredAltarData.get(level).layoutVersion());
        ACTIVE.put(level, runtime);
        syncWatchers(level, runtime);
        return runtime;
    }

    private static void syncWatchers(ServerLevel level, Runtime runtime) {
        var end = runtime.packet(false);
        runtime.watchers.removeIf(player -> {
            if (player.level() != level || player.isRemoved()) return true;
            if (CovenantTimeline.visibleFrom(runtime.altarLayout, player.position())) return false;
            send(player, end);
            return true;
        });
        for (var player : level.players()) {
            if (CovenantTimeline.visibleFrom(runtime.altarLayout, player.position())
                    && canReceive(player) && runtime.watchers.add(player))
                send(player, runtime.packet(true));
        }
    }

    private static void send(ServerPlayer player, CovenantPacket packet) {
        if (canReceive(player)) PacketDistributor.sendToPlayer(player, packet);
    }

    private static boolean canReceive(ServerPlayer player) {
        return player.connection != null && NetworkRegistry.hasChannel(player.connection, CovenantPacket.TYPE.id());
    }

    private static void syncViewer(ServerPlayer viewer) {
        var level = viewer.serverLevel();
        if (!level.dimension().equals(UnknownRealm.KEY) || !canReceive(viewer)) return;
        var data = ShatteredAltarData.get(level);
        var ritual = data.covenant();
        if (ritual == null || !CovenantTimeline.visibleFrom(data.layoutVersion(), viewer.position())) return;
        var runtime = ACTIVE.get(level);
        if (runtime != null && runtime.ritual.equals(ritual)) runtime.watchers.add(viewer);
        send(viewer, new CovenantPacket(ritual.id, ritual.start, data.layoutVersion(), true));
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer viewer) syncViewer(viewer);
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer viewer) syncViewer(viewer);
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer viewer) syncViewer(viewer);
    }

    private static void release(ServerLevel level, boolean notify) {
        var runtime = ACTIVE.remove(level);
        if (runtime == null) return;
        level.getChunkSource().removeRegionTicket(TICKET, CORE_CHUNK, 2, runtime.ritual.id, true);
        if (notify) for (var player : runtime.watchers) {
            if (player.level() == level && !player.isRemoved())
                send(player, runtime.packet(false));
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) release(level, false);
    }

    private static void beat(ServerLevel level, int altarLayout, int age) {
        if (age < CovenantTimeline.SKY) {
            var pillars = CovenantPillars.forLayout(altarLayout);
            for (int i = 0; i < pillars.size(); i++) {
                if (age != CovenantPillars.ignitionTick(i, pillars.size())) continue;
                var tip = pillars.get(i).tip();
                level.playSound(null, tip.x, tip.y, tip.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                        5F, .55F + (i % 8) * .07F);
            }
        }
        switch (age) {
            case CovenantTimeline.SKY -> level.playSound(null, CORE, SoundEvents.PORTAL_AMBIENT, SoundSource.HOSTILE, 2F, .44F);
            case CovenantTimeline.RIFT -> level.playSound(null, CORE, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 2F, .59F);
            case CovenantTimeline.SWORD_IMPACT -> {
                level.playSound(null, CORE, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.7F, .51F);
                level.playSound(null, CORE, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 1.4F, .68F);
            }
            case CovenantTimeline.EMERGE -> level.playSound(null, CORE, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 1.9F, .66F);
            case CovenantTimeline.LAND -> level.playSound(null, CORE, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.8F, .54F);
            case CovenantTimeline.GRIP + 3 -> level.playSound(null, CORE, SoundEvents.TRIDENT_RETURN, SoundSource.HOSTILE, 1.4F, .66F);
            default -> { }
        }
    }
}
