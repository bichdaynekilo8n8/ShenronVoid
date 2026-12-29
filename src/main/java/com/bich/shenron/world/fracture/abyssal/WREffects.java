package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;

public final class WREffects {
   public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, "shenronvoid");
   public static final net.neoforged.neoforge.registries.DeferredHolder<MobEffect, MobEffect> SCULK_DAZE = EFFECTS.register("sculk_daze", () -> new MobEffect(MobEffectCategory.HARMFUL, 940644) {});

   private WREffects() {
   }
}
