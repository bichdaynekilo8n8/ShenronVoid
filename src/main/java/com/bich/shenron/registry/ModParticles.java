package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.particle.VoidSlashSwingOptions;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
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

    /** Seven-frame silver-white swing used by Void Slash only. */
    public static final Supplier<ParticleType<VoidSlashSwingOptions>> VOID_SLASH_SWING =
            PARTICLES.register("void_slash_swing", () -> new ParticleType<VoidSlashSwingOptions>(false) {
                @Override
                public MapCodec<VoidSlashSwingOptions> codec() {
                    return VoidSlashSwingOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, VoidSlashSwingOptions> streamCodec() {
                    return VoidSlashSwingOptions.STREAM_CODEC;
                }
            });

    private ModParticles() {
    }
}
