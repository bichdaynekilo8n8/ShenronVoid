package com.bich.shenron.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;

/** Data-driven damage types in data/shenronvoid/damage_type. */
public final class ModDamageTypes {
    public static final ResourceKey<DamageType> SHENRON_VOID = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "shenron_void"));

    private ModDamageTypes() {
    }
}
