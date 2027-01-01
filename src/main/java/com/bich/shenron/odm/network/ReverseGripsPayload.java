package com.bich.shenron.odm.network;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record ReverseGripsPayload(UUID player, boolean reversed) implements CustomPacketPayload {
   public static final Type<ReverseGripsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "reverse_grips"));
   public static final StreamCodec<FriendlyByteBuf, ReverseGripsPayload> STREAM_CODEC = StreamCodec.of((buf, p) -> {
      buf.writeUUID(p.player);
      buf.writeBoolean(p.reversed);
   }, buf -> new ReverseGripsPayload(buf.readUUID(), buf.readBoolean()));

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
