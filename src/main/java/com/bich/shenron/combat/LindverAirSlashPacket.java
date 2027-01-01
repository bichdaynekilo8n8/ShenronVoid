package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A server-confirmed flight segment, including the exact endpoint on impact. */
public record LindverAirSlashPacket(ResourceLocation dimension, int casterId, UUID owner, long cast, long tick, int age,
                                   Vec3 from, Vec3 forward, Vec3 span, float distance,
                                   boolean impact) implements CustomPacketPayload {
    public static final Type<LindverAirSlashPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_air_slash"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LindverAirSlashPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.casterId);
                buf.writeUUID(packet.owner);
                buf.writeVarLong(packet.cast);
                buf.writeVarLong(packet.tick);
                buf.writeByte(packet.age);
                buf.writeVec3(packet.from);
                writeAxis(buf, packet.forward);
                writeAxis(buf, packet.span);
                buf.writeFloat(packet.distance);
                buf.writeBoolean(packet.impact);
            },
            buf -> new LindverAirSlashPacket(buf.readResourceLocation(), buf.readVarInt(),
                    buf.readUUID(), buf.readVarLong(), buf.readVarLong(), buf.readUnsignedByte(), buf.readVec3(), readAxis(buf), readAxis(buf),
                    buf.readFloat(), buf.readBoolean()));

    public Vec3 to() {
        return from.add(forward.scale(distance));
    }

    @Override
    public Type<LindverAirSlashPacket> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_air_slash_2").playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    if (context.player().level().dimension().location().equals(packet.dimension))
                        NeoForge.EVENT_BUS.post(new Received(packet));
                }));
    }

    private static void writeAxis(RegistryFriendlyByteBuf buf, Vec3 axis) {
        buf.writeFloat((float) axis.x);
        buf.writeFloat((float) axis.y);
        buf.writeFloat((float) axis.z);
    }

    private static Vec3 readAxis(RegistryFriendlyByteBuf buf) {
        return new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static final class Received extends Event {
        public final LindverAirSlashPacket packet;

        private Received(LindverAirSlashPacket packet) {
            this.packet = packet;
        }
    }
}
