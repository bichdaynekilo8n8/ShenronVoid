package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record WeatherAffectsODMPayload(boolean enabled) implements CustomPacketPayload {
   public static final Type<WeatherAffectsODMPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "weather_affects_odm"));
   public static final StreamCodec<FriendlyByteBuf, WeatherAffectsODMPayload> STREAM_CODEC = StreamCodec.of(
      WeatherAffectsODMPayload::write, WeatherAffectsODMPayload::read
   );

   private static WeatherAffectsODMPayload read(FriendlyByteBuf buf) {
      return new WeatherAffectsODMPayload(buf.readBoolean());
   }

   private static void write(FriendlyByteBuf buf, WeatherAffectsODMPayload payload) {
      buf.writeBoolean(payload.enabled);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
