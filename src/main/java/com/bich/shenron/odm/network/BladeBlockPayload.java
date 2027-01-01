package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeBlockPayload(boolean blocking) implements CustomPacketPayload {
   public static final Type<BladeBlockPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_block"));
   public static final StreamCodec<FriendlyByteBuf, BladeBlockPayload> STREAM_CODEC = new StreamCodec<FriendlyByteBuf, BladeBlockPayload>() {
      public BladeBlockPayload decode(FriendlyByteBuf buf) {
         return new BladeBlockPayload(buf.readBoolean());
      }

      public void encode(FriendlyByteBuf buf, BladeBlockPayload payload) {
         buf.writeBoolean(payload.blocking());
      }
   };

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
