package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeReloadPayload() implements CustomPacketPayload {
   public static final Type<BladeReloadPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_reload"));
   public static final StreamCodec<FriendlyByteBuf, BladeReloadPayload> STREAM_CODEC = StreamCodec.unit(new BladeReloadPayload());

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
