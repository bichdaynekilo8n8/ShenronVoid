package com.bich.shenron.combat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ServerPlayer;

/** Server-to-client only. No client class is loaded by the dedicated server. */
public record AbsoluteCommandPacket(UUID owner, int command, int ticks, int stage, boolean violated,
                                    long tick, long serial) implements CustomPacketPayload {
    public static final int CLEAR = 0, PREPARATION = 1, SEALED = 2, RESTORED = 3, OBEYED = 4,
            ENFORCEMENT = 5, FAILED_VERDICT = 6;
    private static final AtomicLong SERIAL = new AtomicLong();
    public static final Map<UUID, AbsoluteCommandPacket> INBOX = new ConcurrentHashMap<>();
    public static final Type<AbsoluteCommandPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "absolute_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AbsoluteCommandPacket> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeUUID(p.owner); b.writeVarInt(p.command); b.writeVarInt(p.ticks); b.writeVarInt(p.stage);
                b.writeBoolean(p.violated); b.writeVarLong(p.tick); b.writeVarLong(p.serial);
            }, b -> new AbsoluteCommandPacket(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readBoolean(), b.readVarLong(), b.readVarLong()));
    static long nextSerial() { return SERIAL.incrementAndGet(); }
    static AbsoluteCommandPacket cue(ServerPlayer player, UUID owner, int command, int ticks, int stage, boolean violated) {
        return new AbsoluteCommandPacket(owner, command, ticks, stage, violated, player.level().getGameTime(), nextSerial());
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("absolute_command_2").playToClient(TYPE, STREAM_CODEC, (packet, context) ->
                context.enqueueWork(() -> INBOX.merge(packet.owner, packet, (a, b) -> a.serial > b.serial ? a : b)));
    }
}
