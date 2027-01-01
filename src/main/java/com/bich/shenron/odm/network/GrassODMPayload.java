package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record GrassODMPayload(boolean allowed) implements CustomPacketPayload {
   public static final Type<GrassODMPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "grass_odm"));
   public static final StreamCodec<FriendlyByteBuf, GrassODMPayload> STREAM_CODEC = StreamCodec.of(GrassODMPayload::write, GrassODMPayload::read);

   private static GrassODMPayload read(FriendlyByteBuf buf) {
      return new GrassODMPayload(buf.readBoolean());
   }

   private static void write(FriendlyByteBuf buf, GrassODMPayload payload) {
      buf.writeBoolean(payload.allowed);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
