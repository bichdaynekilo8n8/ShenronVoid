package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The selected footprint and the actual impact are separate server receipts. */
public record ThunderstormVisualPacket(ResourceLocation dimension, int owner, long cast, int strike,
                                       Stage stage, long start, long end, Vec3 point) implements CustomPacketPayload {
    public enum Stage { CHARGE, WARNING, IMPACT, CANCEL }

    public static final double VIEW_DISTANCE = 96;
    public static final double STRIKE_HEIGHT = 13;
    public static final int IMPACT_LIFE = 12;
    public static final Type<ThunderstormVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "thunderstorm_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, ThunderstormVisualPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.owner);
                buf.writeVarLong(packet.cast);
                buf.writeByte(packet.strike);
                buf.writeEnum(packet.stage);
                buf.writeVarLong(packet.start);
                buf.writeVarLong(packet.end);
                buf.writeVec3(packet.point);
            }, buf -> new ThunderstormVisualPacket(buf.readResourceLocation(), buf.readVarInt(), buf.readVarLong(),
                    buf.readUnsignedByte(), buf.readEnum(Stage.class), buf.readVarLong(), buf.readVarLong(), buf.readVec3()));

    void send(ServerLevel level) {
        if (stage == Stage.CANCEL) PacketDistributor.sendToPlayersInDimension(level, this);
        else PacketDistributor.sendToPlayersNear(level, null, point.x, point.y, point.z, VIEW_DISTANCE + 16, this);
    }

    @Override public Type<ThunderstormVisualPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("thunderstorm_visual_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public record Key(int owner, long cast, int strike) {}

    public Key key() { return new Key(owner, cast, strike); }

    public static final class Received extends Event {
        public final ThunderstormVisualPacket packet;

        private Received(ThunderstormVisualPacket packet) { this.packet = packet; }
    }
}
