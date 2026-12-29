package com.bich.shenron.odm.network;

import com.bich.shenron.odm.OdmItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BladeAirSwingPayload() implements CustomPacketPayload {
    public static final Type<BladeAirSwingPayload> TYPE = new Type<>(OdmItems.id("blade_air_swing"));
    public static final BladeAirSwingPayload INSTANCE = new BladeAirSwingPayload();
    public static final StreamCodec<FriendlyByteBuf, BladeAirSwingPayload> CODEC = StreamCodec.unit(INSTANCE);
    @Override public Type<BladeAirSwingPayload> type() { return TYPE; }
}
