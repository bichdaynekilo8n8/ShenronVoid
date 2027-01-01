package com.bich.shenron.reborn.monster;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class BEDAttachments {
   private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "shenronvoid");
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<BEDState>> STATE = TYPES.register(
      "reborn_state", () -> AttachmentType.builder(() -> new BEDState("", Long.MIN_VALUE)).sync(BEDState.STREAM_CODEC.cast()).build()
   );
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<ServerData>> SERVER = TYPES.register(
      "reborn_server", () -> AttachmentType.builder(ServerData::new).serialize(ServerData.CODEC).build()
   );
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<Phase2>> PHASE2 = TYPES.register(
      "reborn_phase2", () -> AttachmentType.builder(() -> Phase2.NONE).serialize(Phase2.CODEC.codec()).sync(Phase2.STREAM_CODEC.cast()).build()
   );
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<Laser>> LASER = TYPES.register(
      "reborn_laser", () -> AttachmentType.builder(() -> Laser.NONE).sync(Laser.STREAM_CODEC.cast()).build()
   );

   public static final DeferredHolder<AttachmentType<?>, AttachmentType<DragonCast>> CAST = TYPES.register(
         "eternity_cast", () -> AttachmentType.builder(() -> DragonCast.NONE).sync(DragonCast.CODEC.cast()).build());
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<FlightCue>> FLIGHT = TYPES.register(
      "reborn_flight", () -> AttachmentType.builder(() -> FlightCue.NONE).sync(FlightCue.CODEC.cast()).build()
   );
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> FLYING = TYPES.register(
      "eternity_flight", () -> AttachmentType.builder(() -> false).sync(net.minecraft.network.codec.ByteBufCodecs.BOOL.cast()).build()
   );

   public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> FIREBALL = TYPES.register(
      "reborn_fireball", () -> AttachmentType.builder(() -> false).sync(net.minecraft.network.codec.ByteBufCodecs.BOOL.cast()).build()
   );
   public static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> CHAIN_ANCHOR = TYPES.register(
      "eternity_chain_anchor", () -> AttachmentType.builder(() -> Long.MIN_VALUE)
         .serialize(com.mojang.serialization.Codec.LONG).sync(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG.cast()).build()
   );

   private BEDAttachments() {
   }

   public static void register(IEventBus modEventBus) {
      TYPES.register(modEventBus);
   }
}
