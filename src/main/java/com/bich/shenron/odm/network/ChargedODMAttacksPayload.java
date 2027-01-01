package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record ChargedODMAttacksPayload(boolean enabled) implements CustomPacketPayload {
   public static final Type<ChargedODMAttacksPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "charged_odm_attacks"));
   public static final StreamCodec<FriendlyByteBuf, ChargedODMAttacksPayload> STREAM_CODEC = StreamCodec.of(
      ChargedODMAttacksPayload::write, ChargedODMAttacksPayload::read
   );

   private static ChargedODMAttacksPayload read(FriendlyByteBuf buf) {
      return new ChargedODMAttacksPayload(buf.readBoolean());
   }

   private static void write(FriendlyByteBuf buf, ChargedODMAttacksPayload payload) {
      buf.writeBoolean(payload.enabled);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
