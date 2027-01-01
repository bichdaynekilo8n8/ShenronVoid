package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record KineticOdmImpactPayload(float speed) implements CustomPacketPayload {
   public static final Type<KineticOdmImpactPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "kinetic_odm_impact"));
   public static final StreamCodec<FriendlyByteBuf, KineticOdmImpactPayload> STREAM_CODEC = StreamCodec.of(
      KineticOdmImpactPayload::write, KineticOdmImpactPayload::read
   );

   private static KineticOdmImpactPayload read(FriendlyByteBuf buf) {
      return new KineticOdmImpactPayload(buf.readFloat());
   }

   private static void write(FriendlyByteBuf buf, KineticOdmImpactPayload payload) {
      buf.writeFloat(payload.speed);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
