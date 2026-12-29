package com.bich.shenron.odm.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;

/** A creative inventory gesture. The server supplies both stacks. */
public record SetHarnessGearPayload(int source) implements CustomPacketPayload {
   public static final int TAKE_TO_INVENTORY = -1;
   public static final Type<SetHarnessGearPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "set_harness_gear"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SetHarnessGearPayload> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, SetHarnessGearPayload::source, SetHarnessGearPayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
