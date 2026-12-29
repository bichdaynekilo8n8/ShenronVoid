package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.BEDConfig;
import java.util.function.Supplier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import org.jetbrains.annotations.Nullable;

public enum MonsterKind {
   ENDER_DRAGON(() -> EntityType.ENDER_DRAGON, "better_ender_dragon", BEDConfig.DRAGON_ENABLED, BEDConfig.DRAGON_SPAWN_ANIMATION, 3.0, 0.8);

   public static final String SPAWN = "spawn";
   public static final int DEATH_BLEND_TICKS = 5;
   private static final MonsterKind[] VALUES = values();
   private final Supplier<EntityType<?>> type;
   private final String model;
   private final BooleanValue enabled;
   private final BooleanValue spawnAnimation;
   private final double spawnSeconds;
   private final double deathSeconds;

   MonsterKind(Supplier<EntityType<?>> type, String model, BooleanValue enabled, BooleanValue spawnAnimation, double spawnSeconds, double deathSeconds) {
      this.type = type;
      this.model = model;
      this.enabled = enabled;
      this.spawnAnimation = spawnAnimation;
      this.spawnSeconds = spawnSeconds;
      this.deathSeconds = deathSeconds;
   }

   public static @Nullable MonsterKind of(Entity entity) {
      EntityType<?> type = entity.getType();

      for (MonsterKind kind : VALUES) {
         if (kind.type.get() == type) {
            return kind;
         }
      }

      return null;
   }

   public EntityType<?> type() {
      return this.type.get();
   }

   public String model() {
      return this.model;
   }

   public BooleanValue enabledValue() {
      return this.enabled;
   }

   public boolean enabled() {
      return BEDConfig.on(this.enabled);
   }

   public boolean spawnAnimation() {
      return this.enabled() && BEDConfig.on(this.spawnAnimation);
   }

   public double spawnSeconds() {
      return this.spawnSeconds;
   }

   public double deathSeconds() {
      return this.deathSeconds;
   }

   public int spawnTicks() {
      return (int)Math.ceil(this.spawnSeconds * 20.0);
   }

   public int deathTicks() {
      return Math.max(20, 5 + (int)Math.ceil(this.deathSeconds * 20.0));
   }
}
