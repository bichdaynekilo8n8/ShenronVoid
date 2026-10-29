package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** Standalone silver visual effects; no Cataclysm/Forge dependency. */
public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(BuiltInRegistries.PARTICLE_TYPE, ShenronMod.MODID);

    public static final Supplier<SimpleParticleType> STORM_TRAIL =
            PARTICLES.register("storm_trail", () -> new SimpleParticleType(false));

    public static final Supplier<SimpleParticleType> SANDSTORM_MIST =
            PARTICLES.register("sandstorm_mist", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
