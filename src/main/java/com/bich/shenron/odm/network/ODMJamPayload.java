package com.bich.shenron.odm.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record ODMJamPayload(int durationMs, boolean releaseHooks) implements CustomPacketPayload {
   public static final Type<ODMJamPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "odm_jam"));
   public static final StreamCodec<RegistryFriendlyByteBuf, ODMJamPayload> STREAM_CODEC = new StreamCodec<RegistryFriendlyByteBuf, ODMJamPayload>() {
      public ODMJamPayload decode(RegistryFriendlyByteBuf buf) {
         return new ODMJamPayload(buf.readVarInt(), buf.readBoolean());
      }

      public void encode(RegistryFriendlyByteBuf buf, ODMJamPayload payload) {
         buf.writeVarInt(payload.durationMs);
         buf.writeBoolean(payload.releaseHooks);
      }
   };

   public ODMJamPayload(int durationMs) {
      this(durationMs, false);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
