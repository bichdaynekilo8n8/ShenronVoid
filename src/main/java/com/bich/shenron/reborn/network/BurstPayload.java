package com.bich.shenron.reborn.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** One server cue reconstructs all the original radial particle emitters on nearby clients. */
public record BurstPayload(boolean plasma, double x, double y, double z, double radius, float scale)
        implements CustomPacketPayload {
    public static final Type<BurstPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "reborn_burst"));
    public static final StreamCodec<ByteBuf, BurstPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, BurstPayload::plasma, ByteBufCodecs.DOUBLE, BurstPayload::x,
            ByteBufCodecs.DOUBLE, BurstPayload::y, ByteBufCodecs.DOUBLE, BurstPayload::z,
            ByteBufCodecs.DOUBLE, BurstPayload::radius, ByteBufCodecs.FLOAT, BurstPayload::scale,
            BurstPayload::new);
    @Override public Type<BurstPayload> type() { return TYPE; }
}
