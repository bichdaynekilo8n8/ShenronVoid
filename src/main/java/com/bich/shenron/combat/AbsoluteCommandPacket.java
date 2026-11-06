package com.bich.shenron.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Server-to-client only. No client class is loaded by the dedicated server. */
@EventBusSubscriber(modid = "shenronvoid", bus = EventBusSubscriber.Bus.MOD)
public record AbsoluteCommandPacket(UUID owner, int command, int ticks, int stage) implements CustomPacketPayload {
    public static final int CLEAR = 0, COMMAND = 1, SEALED = 2, RESTORED = 3, OBEYED = 4;
    public static final Map<UUID, AbsoluteCommandPacket> INBOX = new ConcurrentHashMap<>();
    public static final Type<AbsoluteCommandPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "absolute_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AbsoluteCommandPacket> STREAM_CODEC = StreamCodec.of(
            (b, p) -> { b.writeUUID(p.owner); b.writeVarInt(p.command); b.writeVarInt(p.ticks); b.writeVarInt(p.stage); },
            b -> new AbsoluteCommandPacket(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("absolute_command_1").playToClient(TYPE, STREAM_CODEC, (packet, context) ->
                context.enqueueWork(() -> INBOX.put(packet.owner, packet)));
    }
}
