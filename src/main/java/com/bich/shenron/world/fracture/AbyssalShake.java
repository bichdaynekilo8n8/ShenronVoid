package com.bich.shenron.world.fracture;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

record AbyssalShake(float strength, int ticks) implements CustomPacketPayload {
    static final Type<AbyssalShake> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "abyssal_shake"));

    @Override public Type<AbyssalShake> type() { return TYPE; }

    static void register(PayloadRegistrar registrar) {
        StreamCodec<RegistryFriendlyByteBuf, AbyssalShake> codec = StreamCodec.of(
                (buf, packet) -> { buf.writeFloat(packet.strength); buf.writeVarInt(packet.ticks); },
                buf -> new AbyssalShake(buf.readFloat(), buf.readVarInt()));
        registrar.playToClient(TYPE, codec, (packet, context) -> context.enqueueWork(() ->
                com.bich.shenron.client.renderer.abyssal.ClientFightEffects.addScreenShake(packet.strength, packet.ticks)));
    }

    static void sendShake(ServerLevel level, double x, double y, double z, double radius, float strength, int ticks) {
        for (var player : level.players()) {
            double distance = Math.sqrt(player.distanceToSqr(x, y, z));
            if (distance <= radius) PacketDistributor.sendToPlayer(player,
                    new AbyssalShake(strength * (1 - .75F * (float)(distance / radius)), ticks));
        }
    }
}
