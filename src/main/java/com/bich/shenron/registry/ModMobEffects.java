package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverTraumaEffect;
import com.bich.shenron.world.NoOxygenEffect;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Mod status effect registration. */
public final class ModMobEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, ShenronMod.MODID);

    public static final DeferredHolder<MobEffect, MobEffect> LINDVER_TRAUMA =
            MOB_EFFECTS.register("lindver_trauma", LindverTraumaEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> INJURY =
            MOB_EFFECTS.register("injury", com.bich.shenron.combat.ShenronInjuryEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> VORTEX =
            MOB_EFFECTS.register("vortex", com.bich.shenron.combat.VortexEffect::new);

    public static final DeferredHolder<MobEffect, MobEffect> NO_OXYGEN =
            MOB_EFFECTS.register("no_oxygen", NoOxygenEffect::new);

    private ModMobEffects() { }
}
