package com.bich.shenron.reborn.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;

public record ShakePayload(float strength, int ticks) implements CustomPacketPayload {
   public static final Type<ShakePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("betterenderdragon", "shake"));
   public static final StreamCodec<ByteBuf, ShakePayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.FLOAT, ShakePayload::strength, ByteBufCodecs.VAR_INT, ShakePayload::ticks, ShakePayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
