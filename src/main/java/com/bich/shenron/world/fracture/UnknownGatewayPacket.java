package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

public record UnknownGatewayPacket(Scene scene, int resonance, Scene existing) implements CustomPacketPayload {
    public enum Travel implements CustomPacketPayload {
        START, ARRIVE, CANCEL;

        private static final Type<Travel> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "gateway_travel"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Travel> CODEC =
                StreamCodec.of(RegistryFriendlyByteBuf::writeEnum, buf -> buf.readEnum(Travel.class));

        @Override public Type<Travel> type() { return ID; }
    }

    public enum Stage { OPENING, OPEN, RETURN, PREVIEW, CLOSE_PREVIEW, CLOSING, FAILED }
    public record Scene(Stage stage, BlockPos base, BlockPos focus, Direction facing, int elapsed,
                        int duration, List<BlockPos> pads, int carrierId, boolean legacy, long seed,
                        boolean paused, boolean valid, boolean offHand) {
        public Scene(Stage stage, BlockPos base, BlockPos focus, Direction facing, int elapsed,
                     int duration, List<BlockPos> pads, int carrierId, boolean legacy) {
            this(stage, base, focus, facing, elapsed, duration, pads, carrierId, legacy,
                    base.asLong(), false, true, false);
        }

        public double age(long sincePacket, float partial) {
            return Math.min(duration, elapsed + (paused ? 0 : Math.max(0, sincePacket + partial)));
        }
    }

    public record Received(UnknownGatewayPacket packet, long receivedAt) {
        public double age(long now, float partial) {
            var scene = packet.scene;
            return scene.age(now - receivedAt, partial);
        }
    }

    public UnknownGatewayPacket(Scene scene, int resonance) { this(scene, resonance, null); }

    public static final Type<UnknownGatewayPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "unknown_gateway"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UnknownGatewayPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeByte(packet.resonance);
                write(buf, packet.scene);
                write(buf, packet.existing);
            }, UnknownGatewayPacket::decode);
    private static final WeakHashMap<Level, Received> CLIENT = new WeakHashMap<>();

    private static UnknownGatewayPacket decode(RegistryFriendlyByteBuf buf) {
        int resonance = Math.clamp(buf.readByte(), 0, 5);
        return new UnknownGatewayPacket(read(buf), resonance, read(buf));
    }

    private static void write(RegistryFriendlyByteBuf buf, Scene scene) {
        buf.writeBoolean(scene != null);
        if (scene == null) return;
        buf.writeEnum(scene.stage);
        buf.writeBlockPos(scene.base);
        buf.writeBlockPos(scene.focus);
        buf.writeEnum(scene.facing);
        buf.writeVarInt(scene.elapsed);
        buf.writeVarInt(scene.duration);
        buf.writeVarInt(scene.carrierId);
        buf.writeBoolean(scene.legacy);
        buf.writeLong(scene.seed);
        // Bit 1 is reserved for compatibility with the previous gateway packet.
        int flags = (scene.paused ? 1 : 0) | (scene.valid ? 4 : 0) | (scene.offHand ? 8 : 0);
        buf.writeByte(flags);
        buf.writeByte(scene.pads.size());
        for (var pad : scene.pads) buf.writeBlockPos(pad);
    }

    private static Scene read(RegistryFriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        var stage = buf.readEnum(Stage.class);
        var base = buf.readBlockPos();
        var focus = buf.readBlockPos();
        var facing = buf.readEnum(Direction.class);
        int elapsed = buf.readVarInt(), duration = buf.readVarInt(), carrierId = buf.readVarInt();
        boolean legacy = buf.readBoolean();
        long seed = buf.readLong();
        int flags = buf.readUnsignedByte();
        int count = buf.readUnsignedByte();
        if (count > GatewayGeometry.POINTS || !facing.getAxis().isHorizontal() || duration < 0 || duration > UnknownGateway.DURATION
                || stage == Stage.OPENING && duration == 0 || elapsed < 0 || elapsed > duration)
            throw new IllegalArgumentException("Invalid gateway scene");
        var pads = new ArrayList<BlockPos>(count);
        for (int i = 0; i < count; i++) pads.add(buf.readBlockPos());
        return new Scene(stage, base, focus, facing, elapsed, duration, List.copyOf(pads), carrierId, legacy, seed,
                (flags & 1) != 0, (flags & 4) != 0, (flags & 8) != 0);
    }

    @Override public Type<UnknownGatewayPacket> type() { return TYPE; }

    public static Received client(Level level) { return CLIENT.get(level); }

    public static boolean suppresses(Level level, Vec3 position) {
        var received = client(level);
        var scene = received == null ? null : received.packet.scene;
        return scene != null && scene.stage == Stage.OPENING && !scene.paused
                && position.distanceToSqr(Vec3.atBottomCenterOf(scene.base)) <= UnknownGateway.QUIET_RADIUS * UnknownGateway.QUIET_RADIUS;
    }

    static void send(ServerPlayer player, UnknownGatewayPacket packet) {
        if (player.connection != null && player.connection.getConnection().channel() != null
                && NetworkRegistry.hasChannel(player.connection, TYPE.id())) PacketDistributor.sendToPlayer(player, packet);
    }

    static void transfer(ServerPlayer player, Travel travel) {
        if (player.connection != null && player.connection.getConnection().channel() != null
                && NetworkRegistry.hasChannel(player.connection, Travel.ID.id())) PacketDistributor.sendToPlayer(player, travel);
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Travel.ID, Travel.CODEC, (travel, context) -> context.enqueueWork(() ->
                com.bich.shenron.client.renderer.GatewayTransition.receive(travel)));
        registrar.playToClient(TYPE, CODEC, (packet, context) -> context.enqueueWork(() -> {
            var level = context.player().level();
            if (level.isClientSide) CLIENT.put(level, new Received(packet, level.getGameTime()));
        }));
    }
}
