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

import java.util.WeakHashMap;

public record UnknownGatewayPacket(Scene scene, int resonance, Scene existing, long recallAt) implements CustomPacketPayload {
    public enum Travel implements CustomPacketPayload {
        START, ARRIVE, CANCEL;

        private static final Type<Travel> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "gateway_travel"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Travel> CODEC =
                StreamCodec.of(RegistryFriendlyByteBuf::writeEnum, buf -> buf.readEnum(Travel.class));

        @Override public Type<Travel> type() { return ID; }
    }

    record Debug(Scene scene) implements CustomPacketPayload {
        private static final Type<Debug> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "gateway_debug"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Debug> CODEC =
                StreamCodec.of((buf, debug) -> write(buf, debug.scene), buf -> new Debug(read(buf)));
        @Override public Type<Debug> type() { return ID; }
    }

    public enum Stage { OPENING, OPEN, RETURN, CLOSING, CANCELLED, FAILED }
    public record Scene(Stage stage, BlockPos base, Direction facing, int height, int elapsed, int duration,
                        int carrierId, long seed, long serverStart, boolean paused, boolean offHand, int collapseAt, boolean night, Vec3 launch) {
        public Scene(Stage stage, BlockPos base, Direction facing, int height, int elapsed, int duration,
                     int carrierId, long seed, long serverStart, boolean paused, boolean offHand, int collapseAt) {
            this(stage, base, facing, height, elapsed, duration, carrierId, seed, serverStart, paused, offHand,
                    collapseAt, false, null);
        }
        public double heightScale() { return height / (double) GatewayGeometry.HEIGHT; }

        public Vec3 center() { return Vec3.atBottomCenterOf(base); }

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

    public UnknownGatewayPacket(Scene scene, int resonance) { this(scene, resonance, null, -1); }

    public static final Type<UnknownGatewayPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "unknown_gateway"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UnknownGatewayPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeByte(packet.resonance);
                buf.writeLong(packet.recallAt);
                write(buf, packet.scene);
                write(buf, packet.existing);
            }, UnknownGatewayPacket::decode);
    private static final WeakHashMap<Level, Received> CLIENT = new WeakHashMap<>(), DEBUG = new WeakHashMap<>();

    private static UnknownGatewayPacket decode(RegistryFriendlyByteBuf buf) {
        int resonance = Math.clamp(buf.readByte(), 0, 5);
        long recall=buf.readLong();
        return new UnknownGatewayPacket(read(buf),resonance,read(buf),recall);
    }

    private static void write(RegistryFriendlyByteBuf buf, Scene scene) {
        buf.writeBoolean(scene != null);
        if (scene == null) return;
        buf.writeEnum(scene.stage);
        buf.writeBlockPos(scene.base);
        buf.writeEnum(scene.facing);
        buf.writeByte(scene.height);
        buf.writeVarInt(scene.elapsed);
        buf.writeVarInt(scene.duration);
        buf.writeVarInt(scene.carrierId);
        buf.writeLong(scene.seed);
        buf.writeLong(scene.serverStart);
        buf.writeByte((scene.paused ? 1 : 0) | (scene.offHand ? 2 : 0) | (scene.night ? 4 : 0) | (scene.launch != null ? 8 : 0));
        buf.writeVarInt(scene.collapseAt);
        if (scene.launch != null) { buf.writeDouble(scene.launch.x); buf.writeDouble(scene.launch.y); buf.writeDouble(scene.launch.z); }
    }

    private static Scene read(RegistryFriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        var stage=buf.readEnum(Stage.class);
        var base=buf.readBlockPos();
        var facing=buf.readEnum(Direction.class);
        int height=buf.readUnsignedByte(), elapsed=buf.readVarInt(), duration=buf.readVarInt(), carrier=buf.readVarInt();
        long seed=buf.readLong(), start=buf.readLong();
        int flags=buf.readUnsignedByte(), collapseAt=buf.readVarInt();
        if (!facing.getAxis().isHorizontal() || height<GatewayGeometry.MIN_HEIGHT || height>GatewayGeometry.HEIGHT
                || duration<=0 || duration>UnknownGateway.DURATION || elapsed<0 || elapsed>duration
                || collapseAt<0 || collapseAt>UnknownGateway.DURATION || carrier<0)
            throw new IllegalArgumentException("Invalid gateway scene");
        Vec3 launch = (flags & 8) != 0 ? new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble()) : null;
        if (launch != null && (!Double.isFinite(launch.lengthSqr()) || launch.distanceToSqr(Vec3.atBottomCenterOf(base)) > 32 * 32))
            throw new IllegalArgumentException("Invalid relic launch point");
        return new Scene(stage,base,facing,height,elapsed,duration,carrier,seed,start,
                (flags&1)!=0,(flags&2)!=0,collapseAt,(flags&4)!=0,launch);
    }

    @Override public Type<UnknownGatewayPacket> type() { return TYPE; }

    public static Received client(Level level) {
        var debug = DEBUG.get(level);
        if (debug != null) {
            var scene = debug.packet.scene;
            var phases = GatewayRitualTimeline.Phase.values();
            int next = GatewayRitualTimeline.phase(scene.duration, scene.elapsed).ordinal()+1;
            int end = next == phases.length ? scene.duration : GatewayRitualTimeline.at(scene.duration, phases[next]);
            if (debug.age(level.getGameTime(), 0) < end) return debug;
        }
        DEBUG.remove(level);
        return CLIENT.get(level);
    }

    static void debug(ServerPlayer player, Scene scene) {
        if (player.connection != null && player.connection.getConnection().channel() != null
                && NetworkRegistry.hasChannel(player.connection, Debug.ID.id())) PacketDistributor.sendToPlayer(player,new Debug(scene));
    }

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
        registrar.playToClient(Debug.ID, Debug.CODEC, (debug, context) -> context.enqueueWork(() -> {
            var level = context.player().level();
            if (level.isClientSide && debug.scene != null)
                DEBUG.put(level, new Received(new UnknownGatewayPacket(debug.scene, 0), level.getGameTime()));
        }));
        registrar.playToClient(Travel.ID, Travel.CODEC, (travel, context) -> context.enqueueWork(() ->
                com.bich.shenron.client.renderer.GatewayTransition.receive(travel)));
        registrar.playToClient(TYPE, CODEC, (packet, context) -> context.enqueueWork(() -> {
            var level = context.player().level();
            if (level.isClientSide) CLIENT.put(level, new Received(packet, level.getGameTime()));
        }));
    }
}
