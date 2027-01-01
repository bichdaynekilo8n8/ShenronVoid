package com.bich.shenron.reborn.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;

public record ScreenFxPayload(byte kind, double x, double y, double z) implements CustomPacketPayload {
   public static final Type<ScreenFxPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("betterenderdragon", "screen_fx"));
   public static final StreamCodec<ByteBuf, ScreenFxPayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.BYTE,
      ScreenFxPayload::kind,
      ByteBufCodecs.DOUBLE,
      ScreenFxPayload::x,
      ByteBufCodecs.DOUBLE,
      ScreenFxPayload::y,
      ByteBufCodecs.DOUBLE,
      ScreenFxPayload::z,
      ScreenFxPayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
