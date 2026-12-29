package com.bich.shenron.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A complete scene for nearby and late-tracking clients. An empty list removes the cast. */
public record VoidCelestialJudgmentPacket(ResourceLocation dimension, UUID owner, long start,
                                         List<VoidCelestialJudgment.Column> columns) implements CustomPacketPayload {
    public static final Type<VoidCelestialJudgmentPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "void_celestial_judgment"));
    public static final StreamCodec<RegistryFriendlyByteBuf, VoidCelestialJudgmentPacket> CODEC =
            StreamCodec.of(VoidCelestialJudgmentPacket::encode, VoidCelestialJudgmentPacket::decode);

    private static void encode(RegistryFriendlyByteBuf buf, VoidCelestialJudgmentPacket packet) {
        buf.writeResourceLocation(packet.dimension);
        buf.writeUUID(packet.owner);
        buf.writeLong(packet.start);
        buf.writeByte(packet.columns.size());
        for (var column : packet.columns) {
            Vec3 source = column.source();
            buf.writeDouble(source.x);
            buf.writeDouble(source.y);
            buf.writeDouble(source.z);
            buf.writeFloat((float) (column.end().x - source.x));
            buf.writeDouble(column.end().y);
            buf.writeFloat((float) (column.end().z - source.z));
            buf.writeFloat(column.radius());
            buf.writeByte(column.fireAge());
            buf.writeBoolean(column.surface());
            buf.writeLong(column.struckAt());
        }
    }

    private static VoidCelestialJudgmentPacket decode(RegistryFriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        UUID owner = buf.readUUID();
        long start = buf.readLong();
        int count = buf.readUnsignedByte();
        if (count > VoidCelestialJudgment.COLUMN_COUNT) throw new IllegalArgumentException("Invalid Judgment column count");
        List<VoidCelestialJudgment.Column> columns = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Vec3 source = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 end = new Vec3(source.x + buf.readFloat(), buf.readDouble(), source.z + buf.readFloat());
            columns.add(new VoidCelestialJudgment.Column(source, end, buf.readFloat(), buf.readUnsignedByte(),
                    buf.readBoolean(), buf.readLong()));
        }
        return new VoidCelestialJudgmentPacket(dimension, owner, start, List.copyOf(columns));
    }

    @Override public Type<VoidCelestialJudgmentPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("void_judgment_1").playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    if (context.player().level().dimension().location().equals(packet.dimension))
                        NeoForge.EVENT_BUS.post(new Received(packet));
                }));
    }

    public static final class Received extends Event {
        public final VoidCelestialJudgmentPacket packet;

        private Received(VoidCelestialJudgmentPacket packet) { this.packet = packet; }
    }
}
