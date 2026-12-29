package com.bich.shenron.reborn;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class BEDSounds {
   private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, "shenronvoid");
   public static final DeferredHolder<SoundEvent, SoundEvent> ORB_FIRE = register("orb_fire");
   public static final DeferredHolder<SoundEvent, SoundEvent> PLASMA_BURST = register("plasma_burst");
   public static final DeferredHolder<SoundEvent, SoundEvent> PHASE3 = register("phase3");
   public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_PHASE1 = register("music_phase1");
   public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_PHASE2 = register("music_phase2");
   public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_PHASE3 = register("music_phase3");

   private BEDSounds() {
   }

   private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
      return SOUNDS.register("reborn_" + name, () -> SoundEvent.createVariableRangeEvent(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("betterenderdragon", name)));
   }

   public static void register(IEventBus modBus) {
      SOUNDS.register(modBus);
   }
}
