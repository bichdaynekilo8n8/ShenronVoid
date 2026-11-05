package com.bich.shenron.mixin.client;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface TemporalParticleAccessor {
    @Accessor("x") double shenron$x();
    @Accessor("y") double shenron$y();
    @Accessor("z") double shenron$z();
}
