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

    public static final DeferredHolder<MobEffect, MobEffect> ABYSSAL_PRESSURE =
            domain("abyssal_pressure", 0x55e5c0);
    public static final DeferredHolder<MobEffect, MobEffect> CURSE_OF_RUIN =
            domain("curse_of_ruin", 0xff653d);
    public static final DeferredHolder<MobEffect, MobEffect> VOID_DISTORTION =
            domain("void_distortion", 0xb079f7);

    private static DeferredHolder<MobEffect, MobEffect> domain(String id, int color) {
        return MOB_EFFECTS.register(id, () -> new MobEffect(
                net.minecraft.world.effect.MobEffectCategory.HARMFUL, color) {});
    }

    private ModMobEffects() { }
    public static final DeferredHolder<MobEffect, MobEffect> HEAVENLY_PRESSURE =
            MOB_EFFECTS.register("heavenly_pressure", () -> new MobEffect(
                    net.minecraft.world.effect.MobEffectCategory.HARMFUL,0xb895dc) {}
                    .addAttributeModifier(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED,
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid","pressure"),
                            -.45,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    public static final DeferredHolder<MobEffect, MobEffect> HEAVENLY_IMPACT =
            MOB_EFFECTS.register("heavenly_impact", () -> new MobEffect(
                    net.minecraft.world.effect.MobEffectCategory.HARMFUL,0xe7bc73) {}
                    .addAttributeModifier(net.neoforged.neoforge.common.NeoForgeMod.CREATIVE_FLIGHT,
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid","grounded"),
                            -1,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
                    .addAttributeModifier(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED,
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid","impact_slow"),
                            -.45,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
}
