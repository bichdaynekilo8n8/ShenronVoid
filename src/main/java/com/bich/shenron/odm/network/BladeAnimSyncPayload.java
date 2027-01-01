package com.bich.shenron.odm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public record BladeAnimSyncPayload(int entityId, Slash action) implements CustomPacketPayload {
   public enum Slash {
      MAIN(1, 9), OFF(2, 9), BOTH(3, 9), CHARGED_MAIN(1, 12), CHARGED_OFF(2, 12), CHARGED_BOTH(3, 13),
      HOLD_MAIN(1, 12), HOLD_OFF(2, 12), HOLD_BOTH(3, 13), CHARGE_STOP(0, 0), GUARD_START(0, 0), GUARD_STOP(0, 0);

      private final int hands;
      private final int ticks;

      Slash(int hands, int ticks) {
         this.hands = hands;
         this.ticks = ticks;
      }

      public boolean usesMainHand() { return (hands & 1) != 0; }
      public boolean usesOffHand() { return (hands & 2) != 0; }
      public boolean dual() { return hands == 3; }
      public boolean charged() { return ticks > 9; }
      public int ticks() { return ticks; }
      public boolean holdingCharge() { return this == HOLD_MAIN || this == HOLD_OFF || this == HOLD_BOTH; }

      public static Slash hold(boolean main, boolean off) {
         return main ? off ? HOLD_BOTH : HOLD_MAIN : HOLD_OFF;
      }

      public static Slash of(boolean main, boolean off, boolean charged) {
         if (main && off) return charged ? CHARGED_BOTH : BOTH;
         if (off) return charged ? CHARGED_OFF : OFF;
         return charged ? CHARGED_MAIN : MAIN;
      }
   }
   public static final Type<BladeAnimSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_anim_sync"));
   public static final StreamCodec<FriendlyByteBuf, BladeAnimSyncPayload> STREAM_CODEC = StreamCodec.of((buf, payload) -> {
      buf.writeVarInt(payload.entityId());
      buf.writeEnum(payload.action());
   }, buf -> new BladeAnimSyncPayload(buf.readVarInt(), buf.readEnum(Slash.class)));

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
