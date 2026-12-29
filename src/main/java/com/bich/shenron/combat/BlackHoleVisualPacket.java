package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** A snapshot of the server's hazard clock, or the confirmed end of that hazard. */
public record BlackHoleVisualPacket(ResourceLocation dimension, UUID id, Vec3 center,
                                    int remaining, float rate) implements CustomPacketPayload {
    public static final int DETONATED = -1;
    public static final int CANCELLED = -2;
    public static final int SYNC_INTERVAL = 12;
    public static final double VIEW_RADIUS = 64;
    public static final Type<BlackHoleVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "black_hole_visual"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlackHoleVisualPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.id);
                buf.writeVec3(packet.center);
                buf.writeShort(packet.remaining);
                buf.writeFloat(packet.rate);
            },
            buf -> new BlackHoleVisualPacket(buf.readResourceLocation(), buf.readUUID(),
                    buf.readVec3(), buf.readShort(), buf.readFloat()));

    @Override
    public Type<BlackHoleVisualPacket> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("black_hole_visual_1").playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    if (context.player().level().dimension().location().equals(packet.dimension))
                        NeoForge.EVENT_BUS.post(new Received(packet));
                }));
    }

    public static final class Received extends Event {
        public final BlackHoleVisualPacket packet;

        private Received(BlackHoleVisualPacket packet) {
            this.packet = packet;
        }
    }
}
