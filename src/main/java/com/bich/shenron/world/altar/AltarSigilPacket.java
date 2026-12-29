package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;
import java.util.WeakHashMap;

/** Authoritative socket visuals and a separate input-only lease signal. */
public record AltarSigilPacket(int layout, boolean available, Stage stage, UUID id, long since,
                               UUID holder, UUID lease) implements CustomPacketPayload {
    public enum Stage { DORMANT, INSERTED, CHARGING, SHATTERING, SUMMONING }
    public enum Action { BEGIN, HOLD, RELEASE }

    public static final AltarSigilPacket HIDDEN = new AltarSigilPacket(0, false, Stage.DORMANT, null, 0, null, null);
    public static final Type<AltarSigilPacket> TYPE = new Type<>(id("altar_sigil"));
    private static final WeakHashMap<Level, AltarSigilPacket> SCENES = new WeakHashMap<>();
    private static final StreamCodec<RegistryFriendlyByteBuf, AltarSigilPacket> CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeVarInt(p.layout);
                b.writeBoolean(p.available);
                b.writeEnum(p.stage);
                b.writeNullable(p.id, RegistryFriendlyByteBuf::writeUUID);
                b.writeLong(p.since);
                b.writeNullable(p.holder, RegistryFriendlyByteBuf::writeUUID);
                b.writeNullable(p.lease, RegistryFriendlyByteBuf::writeUUID);
            },
            b -> new AltarSigilPacket(b.readVarInt(), b.readBoolean(), b.readEnum(Stage.class),
                    b.readNullable(RegistryFriendlyByteBuf::readUUID), b.readLong(),
                    b.readNullable(RegistryFriendlyByteBuf::readUUID), b.readNullable(RegistryFriendlyByteBuf::readUUID)));

    public record Input(UUID token, Action action) implements CustomPacketPayload {
        private static final Type<Input> TYPE = new Type<>(id("altar_sigil_input"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (b, p) -> { b.writeUUID(p.token); b.writeEnum(p.action); },
                b -> new Input(b.readUUID(), b.readEnum(Action.class)));
        @Override public Type<Input> type() { return TYPE; }
    }

    @Override public Type<AltarSigilPacket> type() { return TYPE; }

    public static AltarSigilPacket scene(Level level) { return SCENES.getOrDefault(level, HIDDEN); }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("altar_sigil_1")
                .playToClient(TYPE, CODEC, (packet, context) -> {
                    Level level = context.player().level();
                    if (level.isClientSide && level.dimension().equals(UnknownRealm.KEY)) SCENES.put(level, packet);
                })
                .playToServer(Input.TYPE, Input.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) AltarSigil.input(player, packet);
                });
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }
}
