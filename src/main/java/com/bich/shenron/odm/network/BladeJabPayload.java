package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeJabPayload(float degrees) implements CustomPacketPayload {
   public static final Type<BladeJabPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_jab"));
   public static final StreamCodec<FriendlyByteBuf, BladeJabPayload> STREAM_CODEC = StreamCodec.of(
      (buf, p) -> buf.writeFloat(p.degrees), buf -> new BladeJabPayload(buf.readFloat())
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
