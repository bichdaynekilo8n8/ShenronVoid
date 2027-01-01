package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record KineticOdmDamagePayload(boolean enabled) implements CustomPacketPayload {
   public static final Type<KineticOdmDamagePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "kinetic_odm_damage"));
   public static final StreamCodec<FriendlyByteBuf, KineticOdmDamagePayload> STREAM_CODEC = StreamCodec.of(
      KineticOdmDamagePayload::write, KineticOdmDamagePayload::read
   );

   private static KineticOdmDamagePayload read(FriendlyByteBuf buf) {
      return new KineticOdmDamagePayload(buf.readBoolean());
   }

   private static void write(FriendlyByteBuf buf, KineticOdmDamagePayload payload) {
      buf.writeBoolean(payload.enabled);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
