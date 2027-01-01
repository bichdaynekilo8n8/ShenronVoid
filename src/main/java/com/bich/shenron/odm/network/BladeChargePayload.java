package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeChargePayload(float multiplier) implements CustomPacketPayload {
   public static final Type<BladeChargePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_charge"));
   public static final StreamCodec<FriendlyByteBuf, BladeChargePayload> STREAM_CODEC = new StreamCodec<FriendlyByteBuf, BladeChargePayload>() {
      public BladeChargePayload decode(FriendlyByteBuf buf) {
         return new BladeChargePayload(buf.readFloat());
      }

      public void encode(FriendlyByteBuf buf, BladeChargePayload payload) {
         buf.writeFloat(payload.multiplier());
      }
   };

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
