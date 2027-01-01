package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record AllowODMPayload(boolean allowed) implements CustomPacketPayload {
   public static final Type<AllowODMPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "allow_odm"));
   public static final StreamCodec<FriendlyByteBuf, AllowODMPayload> STREAM_CODEC = StreamCodec.of(AllowODMPayload::write, AllowODMPayload::read);

   private static AllowODMPayload read(FriendlyByteBuf buf) {
      return new AllowODMPayload(buf.readBoolean());
   }

   private static void write(FriendlyByteBuf buf, AllowODMPayload payload) {
      buf.writeBoolean(payload.allowed);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
