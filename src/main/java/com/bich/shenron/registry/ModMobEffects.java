package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverTraumaEffect;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Dedicated NeoForge 1.21.1 status registration for Lindver Skill 11. */
public final class ModMobEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, ShenronMod.MODID);

    public static final DeferredHolder<MobEffect, MobEffect> LINDVER_TRAUMA =
            MOB_EFFECTS.register("lindver_trauma", LindverTraumaEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> INJURY =
            MOB_EFFECTS.register("injury", com.bich.shenron.combat.ShenronInjuryEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> VORTEX =
            MOB_EFFECTS.register("vortex", com.bich.shenron.combat.VortexEffect::new);

    private ModMobEffects() { }
}
