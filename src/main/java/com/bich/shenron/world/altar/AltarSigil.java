package com.bich.shenron.world.altar;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** The altar's one-slot escrow and the input lease preceding the existing Covenant. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class AltarSigil {
    public static final int SIGNAL_INTERVAL = 4;
    public static final int SHATTER_TICKS = 30;
    public static final int RESONANCE_DISTANCE = 32;
    public static final int VIEW_DISTANCE = 48;

    public static double resonanceIntensity(double distance) {
        double t = Math.clamp((RESONANCE_DISTANCE - distance) / (RESONANCE_DISTANCE - 2.0), 0, 1);
        return t * t * (3 - 2 * t);
    }
    private static final int LEASE_TIMEOUT = 12;
    private static final Map<ServerLevel, Runtime> RUNTIMES = new WeakHashMap<>();

    enum StoredStage {
        INSERTED, SHATTERING, SUMMONING, REFUND;

        static StoredStage read(String name) {
            try { return valueOf(name); }
            catch (IllegalArgumentException ignored) { return INSERTED; }
        }
    }

    record Socket(UUID id, UUID depositor, ItemStack stack, StoredStage stage, long start, UUID activator, float yaw) {
        Socket at(StoredStage next, long now) {
            return new Socket(id, depositor, stack, next, now, activator, yaw);
        }
    }

    static final class Channel {
        final UUID token = UUID.randomUUID();
        final UUID player;
        final long opened;
        long started = -1;
        long heartbeat = -1;

        Channel(UUID player, long opened) {
            this.player = player;
            this.opened = opened;
        }

        void hold(long now) {
            if (heartbeat >= 0 && now - heartbeat < SIGNAL_INTERVAL - 1) return;
            heartbeat = now;
            if (started < 0) started = now;
        }

        boolean expired(long now) {
            return now - (heartbeat < 0 ? opened : heartbeat) >= LEASE_TIMEOUT;
        }

        boolean complete(long now) {
            return started >= 0 && !expired(now) && now - started >= CovenantTimeline.CHANNEL;
        }
    }

    private static final class Runtime {
        final Map<UUID, Long> beginAttempts = new HashMap<>();
        final Map<UUID, AltarSigilPacket> views = new HashMap<>();
        Channel channel;
    }

    private AltarSigil() {}

    public static boolean target(int layout, BlockPos pos) {
        return pos.getY() == 0 && pos.distToCenterSqr(0, .5, 0) <= 36 && AltarEncounter.core(layout, pos);
    }

    public static boolean emptyHands(Player player) {
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }

    static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(UnknownRealm.KEY)
                || !(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) return;
        var data = ShatteredAltarData.get(level);
        BlockPos pos = event.getPos();
        if (!target(data.layoutVersion(), pos) || !player.canInteractWithBlock(pos, 0)) return;
        ItemStack stack = event.getItemStack();
        boolean insert = stack.is(ModItems.SHATTERED_VOID_SIGIL.get());
        if (!insert && (event.getHand() != InteractionHand.MAIN_HAND || !emptyHands(player))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        use(level, player, data, stack, insert);
    }

    public static InteractionResult interactCage(ShenronSummoningCageEntity cage, Player player, InteractionHand hand) {
        if (!player.isAlive() || player.isSpectator() || !aimsAtCage(player, cage))
            return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        boolean insert = stack.is(ModItems.SHATTERED_VOID_SIGIL.get());
        if (!insert && (hand != InteractionHand.MAIN_HAND || !emptyHands(player))) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && cage.level() instanceof ServerLevel level) {
            use(level, server, ShatteredAltarData.get(level), stack, insert);
        }
        return InteractionResult.sidedSuccess(cage.level().isClientSide);
    }

    public static boolean aimsAtCage(Player player, ShenronSummoningCageEntity cage) {
        if (cage == null || cage.level() != player.level() || !cage.isPickable()
                || !player.canInteractWithEntity(cage, 0)) return false;
        var eyes = player.getEyePosition();
        var target = player.pick(player.entityInteractionRange(), 1, false);
        var bounds = cage.getBoundingBox();
        if (!bounds.contains(eyes)) return bounds.clip(eyes, target.getLocation()).isPresent();
        // Vanilla can report an immediate entity hit from anywhere inside its box.
        // Require an inward look so turning away still releases the charging lease.
        double inset = .625 * ShenronSummoningCageEntity.MODEL_SCALE;
        var inner = bounds.deflate(inset, 0, inset);
        if (!inner.contains(eyes)) return inner.clip(eyes, target.getLocation()).isPresent();
        return player.getLookAngle().dot(cage.position().add(0, .75 * ShenronSummoningCageEntity.MODEL_SCALE, 0)
                .subtract(eyes)) > 0;
    }

    private static void use(ServerLevel level, ServerPlayer player, ShatteredAltarData data,
                            ItemStack stack, boolean insert) {
        var runtime = runtime(level);
        Socket socket = data.sigil();
        if (AltarCovenant.reserved(level) || runtime.channel != null
                || socket != null && socket.stage != StoredStage.INSERTED) {
            if (insert) player.displayClientMessage(AltarCovenant.Result.BUSY.message(), true);
            return;
        }
        if (insert) {
            if (socket != null) {
                player.displayClientMessage(AltarCovenant.Result.BUSY.message(), true);
                return;
            }
            if (!validCore(level) || !AltarCovenant.canChannel(player)) {
                player.displayClientMessage(AltarCovenant.Result.BLOCKED.message(), true);
                return;
            }
            data.sigil(new Socket(UUID.randomUUID(), player.getUUID(), stack.split(1),
                    StoredStage.INSERTED, level.getGameTime(), null, 0));
            sound(level, SoundEvents.AMETHYST_BLOCK_PLACE, .83F);
            player.displayClientMessage(Component.translatable("message.shenronvoid.covenant.inserted"), true);
        } else if (socket != null && !player.isShiftKeyDown() && AltarCovenant.canChannel(player)) {
            if (give(player, socket.stack)) {
                data.sigil(null);
                sound(level, SoundEvents.TRIDENT_RETURN, 1.15F);
            } else player.displayClientMessage(Component.translatable("message.shenronvoid.covenant.inventory_full"), true);
        } else if (socket == null) {
            player.displayClientMessage(Component.translatable("message.shenronvoid.covenant.hint"), true);
        }
        publish(level, runtime, snapshot(level, data, runtime));
    }

    static void input(ServerPlayer player, AltarSigilPacket.Input input) {
        var level = player.serverLevel();
        if (!level.dimension().equals(UnknownRealm.KEY)) return;
        var data = ShatteredAltarData.get(level);
        var socket = data.sigil();
        if (socket == null || socket.stage != StoredStage.INSERTED) return;
        var runtime = runtime(level);
        long now = level.getGameTime();
        UUID actor = player.getUUID();
        if (input.action() == AltarSigilPacket.Action.BEGIN) {
            if (runtime.channel != null || !socket.id.equals(input.token())
                    || now - runtime.beginAttempts.getOrDefault(actor, now - SIGNAL_INTERVAL) < SIGNAL_INTERVAL) return;
            runtime.beginAttempts.put(actor, now);
            if (!eligible(player, level) || AltarCovenant.reserved(level) || !validCore(level)) return;
            runtime.channel = new Channel(actor, now);
            publish(level, runtime, snapshot(level, data, runtime));
            return;
        }
        var lease = runtime.channel;
        if (lease == null || !lease.player.equals(actor) || !lease.token.equals(input.token())) return;
        if (input.action() == AltarSigilPacket.Action.RELEASE || lease.expired(now)) {
            stop(level, data, runtime);
        } else if (lease.heartbeat < 0 || now - lease.heartbeat >= SIGNAL_INTERVAL - 1) {
            if (!eligible(player, level)) {
                stop(level, data, runtime);
                return;
            }
            boolean first = lease.started < 0;
            lease.hold(now);
            if (first) {
                sound(level, SoundEvents.BEACON_POWER_SELECT, .65F);
                publish(level, runtime, snapshot(level, data, runtime));
            }
        }
    }

    private static boolean eligible(ServerPlayer player, ServerLevel level) {
        return player != null && player.level() == level && player.isShiftKeyDown()
                && emptyHands(player) && AltarCovenant.canChannel(player);
    }

    static void tick(ServerLevel level) {
        var data = ShatteredAltarData.get(level);
        var runtime = runtime(level);
        long now = level.getGameTime();
        Socket socket = data.sigil();
        if (runtime.channel != null) {
            var lease = runtime.channel;
            var player = level.getServer().getPlayerList().getPlayer(lease.player);
            if (socket == null || socket.stage != StoredStage.INSERTED || lease.expired(now)
                    || !eligible(player, level) || AltarCovenant.reserved(level) || !validCore(level)) {
                stop(level, data, runtime);
            } else if (lease.complete(now)) {
                runtime.channel = null;
                socket = new Socket(socket.id, socket.depositor, socket.stack, StoredStage.SHATTERING,
                        now, lease.player, player.getYRot());
                data.sigil(socket);
                sound(level, SoundEvents.AMETHYST_BLOCK_BREAK, .61F);
                publish(level, runtime, snapshot(level, data, runtime));
            }
        }
        if (socket != null && socket.stage == StoredStage.SHATTERING && now - socket.start >= SHATTER_TICKS) {
            var result = AltarCovenant.begin(level, socket.activator, socket.yaw, socket.id);
            if (result == AltarCovenant.Result.STARTED) {
                data.sigil(socket.at(StoredStage.SUMMONING, now));
                sound(level, SoundEvents.RESPAWN_ANCHOR_CHARGE, .63F);
            } else {
                refund(level, data, socket);
            }
            publish(level, runtime, snapshot(level, data, runtime));
        } else if (socket != null && socket.stage == StoredStage.SUMMONING && data.covenant() == null) {
            // Reconcile a saved socket against the existing encounter receipt.
            cinematicFinished(level, socket.id, socket.id.equals(data.encounter()));
        }
        if (now % SIGNAL_INTERVAL == 0) {
            Socket current = data.sigil();
            if (current != null && current.stage == StoredStage.REFUND) deliverRefund(level, data, current);
            runtime.beginAttempts.values().removeIf(tick -> now - tick >= 40);
            publish(level, runtime, snapshot(level, data, runtime));
        }
    }

    static void cinematicFinished(ServerLevel level, UUID id, boolean success) {
        var data = ShatteredAltarData.get(level);
        var socket = data.sigil();
        if (socket == null || !socket.id.equals(id) || socket.stage != StoredStage.SUMMONING) return;
        if (success) data.sigil(null);
        else refund(level, data, socket);
        var runtime = runtime(level);
        publish(level, runtime, snapshot(level, data, runtime));
    }

    private static void refund(ServerLevel level, ShatteredAltarData data, Socket socket) {
        var pending = socket.at(StoredStage.REFUND, level.getGameTime());
        data.sigil(pending);
        if (!deliverRefund(level, data, pending)) {
            var player = level.getServer().getPlayerList().getPlayer(socket.depositor);
            if (player != null) player.displayClientMessage(
                    Component.translatable("message.shenronvoid.covenant.refund_pending"), true);
        }
    }

    private static boolean deliverRefund(ServerLevel level, ShatteredAltarData data, Socket socket) {
        var player = level.getServer().getPlayerList().getPlayer(socket.depositor);
        if (player == null || !player.isAlive() || !give(player, socket.stack)) return false;
        data.sigil(null);
        player.displayClientMessage(Component.translatable("message.shenronvoid.covenant.refunded"), true);
        return true;
    }

    private static boolean give(ServerPlayer player, ItemStack stack) {
        int slot = player.getInventory().getFreeSlot();
        if (slot < 0) return false;
        player.getInventory().setItem(slot, stack.copy());
        player.getInventory().setChanged();
        return true;
    }

    private static Runtime runtime(ServerLevel level) { return RUNTIMES.computeIfAbsent(level, ignored -> new Runtime()); }

    private static boolean validCore(ServerLevel level) {
        return ChunkAvailability.hasChunk(level, BlockPos.ZERO) && AltarEncounter.core(level, BlockPos.ZERO)
                && level.getBlockState(BlockPos.ZERO).isFaceSturdy(level, BlockPos.ZERO, Direction.UP);
    }

    static AltarSigilPacket snapshot(ServerLevel level) {
        return snapshot(level, ShatteredAltarData.get(level), runtime(level));
    }

    private static AltarSigilPacket snapshot(ServerLevel level, ShatteredAltarData data, Runtime runtime) {
        boolean available = validCore(level) && !AltarCovenant.reserved(level);
        int layout = data.layoutVersion();
        var socket = data.sigil();
        if (socket == null) return new AltarSigilPacket(layout, available, AltarSigilPacket.Stage.DORMANT, null, 0, null, null);
        if (runtime.channel != null) {
            var channel = runtime.channel;
            return new AltarSigilPacket(layout, available, AltarSigilPacket.Stage.CHARGING, socket.id,
                    channel.started, channel.player, channel.token);
        }
        var stage = switch (socket.stage) {
            case INSERTED -> AltarSigilPacket.Stage.INSERTED;
            case SHATTERING -> AltarSigilPacket.Stage.SHATTERING;
            case SUMMONING -> AltarSigilPacket.Stage.SUMMONING;
            case REFUND -> AltarSigilPacket.Stage.DORMANT;
        };
        return new AltarSigilPacket(layout, available && socket.stage != StoredStage.REFUND, stage, socket.id,
                socket.start, null, null);
    }

    private static void publish(ServerLevel level, Runtime runtime, AltarSigilPacket packet) {
        ShenronSummoningCageEntity.syncAltar(level, validCore(level), packet);
        runtime.views.keySet().removeIf(id -> {
            var player = level.getPlayerByUUID(id);
            if (!(player instanceof ServerPlayer viewer)) return true;
            if (inView(viewer)) return false;
            if (hasChannel(viewer)) PacketDistributor.sendToPlayer(viewer, AltarSigilPacket.HIDDEN);
            return true;
        });
        for (ServerPlayer viewer : level.players()) {
            if (inView(viewer) && hasChannel(viewer)
                    && !packet.equals(runtime.views.put(viewer.getUUID(), packet))) PacketDistributor.sendToPlayer(viewer, packet);
        }
    }

    private static boolean inView(ServerPlayer player) {
        return player.distanceToSqr(AltarEncounter.anchor()) <= VIEW_DISTANCE * VIEW_DISTANCE;
    }

    private static boolean hasChannel(ServerPlayer player) {
        return player.connection != null && NetworkRegistry.hasChannel(player.connection, AltarSigilPacket.TYPE.id());
    }

    private static void stop(ServerLevel level, ShatteredAltarData data, Runtime runtime) {
        runtime.channel = null;
        sound(level, SoundEvents.BEACON_DEACTIVATE, .85F);
        publish(level, runtime, snapshot(level, data, runtime));
    }

    private static void sound(ServerLevel level, SoundEvent event, float pitch) {
        level.playSound(null, BlockPos.ZERO, event, SoundSource.BLOCKS, 1.25F, pitch);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var level = player.serverLevel();
        var runtime = RUNTIMES.get(level);
        if (runtime != null) {
            if (runtime.channel != null && runtime.channel.player.equals(player.getUUID()))
                stop(level, ShatteredAltarData.get(level), runtime);
            runtime.views.remove(player.getUUID());
        }
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { refresh(event); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { refresh(event); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) { refresh(event); }

    private static void refresh(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            for (Runtime runtime : RUNTIMES.values()) runtime.views.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) RUNTIMES.remove(level);
    }
}
