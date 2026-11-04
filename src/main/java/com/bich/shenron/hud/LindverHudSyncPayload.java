package com.bich.shenron.hud;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Server-authoritative glass-armor value for ONE exact ServerBossEvent id. */
public record LindverHudSyncPayload(UUID barId, float armor, float armorMax, int laserPhase, boolean visible)
        implements CustomPacketPayload {
    public static final Type<LindverHudSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "lindver_glass_hud"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LindverHudSyncPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buffer, payload) -> {
                        buffer.writeUUID(payload.barId());
                        buffer.writeFloat(payload.armor());
                        buffer.writeFloat(payload.armorMax());
                        buffer.writeByte(payload.laserPhase());
                        buffer.writeBoolean(payload.visible());
                    },
                    buffer -> new LindverHudSyncPayload(buffer.readUUID(), buffer.readFloat(),
                            buffer.readFloat(), buffer.readUnsignedByte(), buffer.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
