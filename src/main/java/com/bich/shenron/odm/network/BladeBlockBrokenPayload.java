package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeBlockBrokenPayload() implements CustomPacketPayload {
   public static final Type<BladeBlockBrokenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_block_broken"));
   public static final StreamCodec<FriendlyByteBuf, BladeBlockBrokenPayload> STREAM_CODEC = StreamCodec.of(
      (buf, payload) -> {}, buf -> new BladeBlockBrokenPayload()
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
