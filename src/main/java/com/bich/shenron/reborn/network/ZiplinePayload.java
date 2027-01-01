package com.bich.shenron.reborn.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;

public record ZiplinePayload(int crystalId) implements CustomPacketPayload {
   public static final Type<ZiplinePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("betterenderdragon", "zipline"));
   public static final StreamCodec<ByteBuf, ZiplinePayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, ZiplinePayload::crystalId, ZiplinePayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
