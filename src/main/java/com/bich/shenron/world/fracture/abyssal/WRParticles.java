package com.bich.shenron.world.fracture.abyssal;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;

public final class WRParticles {
   public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES = DeferredRegister.create(Registries.PARTICLE_TYPE, "shenronvoid");
   public static final Supplier<SimpleParticleType> SOUL_WISP = PARTICLE_TYPES.register("soul_wisp", () -> new SimpleParticleType(false));

   private WRParticles() {
   }
}
