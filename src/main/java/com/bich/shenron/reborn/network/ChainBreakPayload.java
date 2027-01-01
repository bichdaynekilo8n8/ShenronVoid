package com.bich.shenron.reborn.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;

public record ChainBreakPayload(double x, double y, double z, long anchor) implements CustomPacketPayload {
   public static final Type<ChainBreakPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("betterenderdragon", "chain_break"));
   public static final StreamCodec<ByteBuf, ChainBreakPayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.DOUBLE,
      ChainBreakPayload::x,
      ByteBufCodecs.DOUBLE,
      ChainBreakPayload::y,
      ByteBufCodecs.DOUBLE,
      ChainBreakPayload::z,
      ByteBufCodecs.VAR_LONG,
      ChainBreakPayload::anchor,
      ChainBreakPayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
