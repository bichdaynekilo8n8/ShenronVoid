package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record RealisticODMPayload(boolean enabled) implements CustomPacketPayload {
   public static final Type<RealisticODMPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "realistic_odm"));
   public static final StreamCodec<FriendlyByteBuf, RealisticODMPayload> STREAM_CODEC = StreamCodec.of(RealisticODMPayload::write, RealisticODMPayload::read);

   private static RealisticODMPayload read(FriendlyByteBuf buf) {
      return new RealisticODMPayload(buf.readBoolean());
   }

   private static void write(FriendlyByteBuf buf, RealisticODMPayload payload) {
      buf.writeBoolean(payload.enabled);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
