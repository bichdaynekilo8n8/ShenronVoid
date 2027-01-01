package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeAOEPayload(int attackType, int animAction, int chargeTimeTicks, float playerSpeed) implements CustomPacketPayload {
   public static final int SPIN_SLASH = 0;
   public static final int UP_SLASH = 1;
   public static final int DOWN_SLASH = 2;
   public static final Type<BladeAOEPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_aoe"));
   public static final StreamCodec<FriendlyByteBuf, BladeAOEPayload> STREAM_CODEC = new StreamCodec<FriendlyByteBuf, BladeAOEPayload>() {
      public BladeAOEPayload decode(FriendlyByteBuf buf) {
         return new BladeAOEPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat());
      }

      public void encode(FriendlyByteBuf buf, BladeAOEPayload payload) {
         buf.writeVarInt(payload.attackType());
         buf.writeVarInt(payload.animAction());
         buf.writeVarInt(payload.chargeTimeTicks());
         buf.writeFloat(payload.playerSpeed());
      }
   };

   public BladeAOEPayload(int attackType, int animAction) {
      this(attackType, animAction, 0, 0.0F);
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
