package com.bich.shenron.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageEffects;
import net.minecraft.world.damagesource.DamageType;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;

import java.util.function.Supplier;

/** Data-driven damage types in data/shenronvoid/damage_type. */
public final class ModDamageTypes {
    public static final ResourceKey<DamageType> SHENRON_VOID = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "shenron_void"));
    public static final ResourceKey<DamageType> BLACK_HOLE_BLAST = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("shenronvoid", "black_hole_blast"));
    public static final ResourceKey<DamageType> NO_OXYGEN = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("shenronvoid", "no_oxygen"));

    public static final EnumProxy<DamageEffects> NO_OXYGEN_EFFECTS = new EnumProxy<>(
            DamageEffects.class, "shenronvoid:no_oxygen", (Supplier<SoundEvent>) ModSounds.NO_OXYGEN::value);

    private ModDamageTypes() {
    }
}
