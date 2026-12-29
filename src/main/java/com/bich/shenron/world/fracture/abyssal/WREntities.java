package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.entity.EntityType.EntityFactory;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;

public final class WREntities {
   public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, "shenronvoid");
   public static final Supplier<EntityType<SculkSpawn>> SCULK_SPAWN = ENTITY_TYPES.register(
      "sculk_spawn", () -> Builder.of(SculkSpawn::new, MobCategory.MONSTER).sized(0.8F, 0.9F).clientTrackingRange(8).noSave().build("sculk_spawn")
   );
   public static final Supplier<EntityType<SculkSpike>> SCULK_SPIKE = ENTITY_TYPES.register(
      "sculk_spike", () -> Builder.<SculkSpike>of(SculkSpike::new, MobCategory.MISC).sized(1.0F, 1.8F).clientTrackingRange(8).updateInterval(2).noSave().build("sculk_spike")
   );
   public static final Supplier<EntityType<SonicWave>> SONIC_WAVE = fx("sonic_wave", SonicWave::new, 1.2F);
   public static final Supplier<EntityType<Shockwave>> SHOCKWAVE = fx("shockwave", Shockwave::new, 1.0F);
   public static final Supplier<EntityType<EchoPulse>> ECHO_PULSE = fx("echo_pulse", EchoPulse::new, 1.0F);
   public static final Supplier<EntityType<SculkMound>> SCULK_MOUND = fx("sculk_mound", SculkMound::new, 1.4F);
   public static final Supplier<EntityType<LeapMarker>> LEAP_MARKER = fx("leap_marker", LeapMarker::new, 1.0F);
   public static final Supplier<EntityType<SoulOrb>> SOUL_ORB = fx("soul_orb", SoulOrb::new, 0.6F);
   public static final Supplier<EntityType<SculkHand>> SCULK_HAND = fx("sculk_hand", SculkHand::new, 1.2F);
   public static final Supplier<EntityType<ShriekerTotem>> SHRIEKER_TOTEM = ENTITY_TYPES.register(
      "shrieker_totem",
      () -> Builder.of(ShriekerTotem::new, MobCategory.MONSTER).sized(0.9F, 1.9F).clientTrackingRange(10).fireImmune().noSave().build("shrieker_totem")
   );

   private static <T extends FxEntity> Supplier<EntityType<T>> fx(String name, EntityFactory<T> factory, float size) {
      return ENTITY_TYPES.register(
         name, () -> Builder.of(factory, MobCategory.MISC).sized(size, size).clientTrackingRange(10).updateInterval(1).fireImmune().noSave().build(name)
      );
   }

   public static void register(net.neoforged.bus.api.IEventBus bus) {
      ENTITY_TYPES.register(bus);
      WRSounds.SOUND_EVENTS.register(bus);
      WRParticles.PARTICLE_TYPES.register(bus);
      WREffects.EFFECTS.register(bus);
      bus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) -> {
         event.put(SCULK_SPAWN.get(), SculkSpawn.createAttributes().build());
         event.put(SHRIEKER_TOTEM.get(), ShriekerTotem.createAttributes().build());
      });
   }

   private WREntities() {
   }
}
