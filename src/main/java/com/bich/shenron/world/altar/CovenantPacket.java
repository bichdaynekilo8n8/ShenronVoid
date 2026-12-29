package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;
import java.util.WeakHashMap;

/** The same absolute scene start is used by new observers and clients that watched the channel. */
public record CovenantPacket(UUID id, long start, int altarLayout, boolean present) implements CustomPacketPayload {
    public static final Type<CovenantPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "altar_covenant"));
    private static final StreamCodec<RegistryFriendlyByteBuf, CovenantPacket> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeUUID(packet.id);
                buffer.writeLong(packet.start);
                buffer.writeVarInt(packet.altarLayout);
                buffer.writeBoolean(packet.present);
            },
            buffer -> new CovenantPacket(buffer.readUUID(), buffer.readLong(), buffer.readVarInt(), buffer.readBoolean()));
    private static final WeakHashMap<Level, CovenantPacket> SCENES = new WeakHashMap<>();

    @Override public Type<CovenantPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("altar_covenant_2").playToClient(TYPE, CODEC,
                (packet, context) -> context.enqueueWork(() -> accept(context.player().level(), packet)));
    }

    private static void accept(Level level, CovenantPacket packet) {
        if (!level.isClientSide || !level.dimension().equals(UnknownRealm.KEY)) return;
        if (packet.present) SCENES.put(level, packet);
        else if (SCENES.get(level) != null && SCENES.get(level).id.equals(packet.id)) SCENES.remove(level);
    }

    public static CovenantPacket scene(Level level) {
        var state = SCENES.get(level);
        if (state != null && level.getGameTime() - state.start >= CovenantTimeline.END) {
            SCENES.remove(level);
            return null;
        }
        return state;
    }
}
