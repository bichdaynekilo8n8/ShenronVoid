package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.particle.AbyssSlashOptions;
import com.bich.shenron.particle.AbyssNovaOptions;
import com.bich.shenron.particle.DarkMeteorOptions;
import com.bich.shenron.particle.BlackHoleOptions;
import com.bich.shenron.particle.CounterBurstOptions;
import com.bich.shenron.particle.Phase3CloneOptions;
import com.bich.shenron.particle.ShenronDeathWaveOptions;
import com.bich.shenron.particle.AreaCurseOptions;
import com.bich.shenron.particle.ShenronHealOptions;
import com.bich.shenron.particle.VoidPulseOptions;
import com.bich.shenron.particle.VoidGraspOptions;
import com.bich.shenron.particle.ThroatGrabOptions;
import com.bich.shenron.particle.VoidTeleportOptions;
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

    public static final Supplier<SimpleParticleType> SOVEREIGN_SOUL =
            PARTICLES.register("sovereign_soul", () -> new SimpleParticleType(false));

    public static final Supplier<SimpleParticleType> STORM_TRAIL =
            PARTICLES.register("storm_trail", () -> new SimpleParticleType(false));

    public static final Supplier<SimpleParticleType> SANDSTORM_MIST =
            PARTICLES.register("sandstorm_mist", () -> new SimpleParticleType(false));

    /** Green entity-following Soul Heal aura, cosmetic only. */
    public static final Supplier<ParticleType<ShenronHealOptions>> PHASE1_HEAL =
            PARTICLES.register("phase1_heal", () -> new ParticleType<ShenronHealOptions>(false) {
                @Override
                public MapCodec<ShenronHealOptions> codec() {
                    return ShenronHealOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, ShenronHealOptions> streamCodec() {
                    return ShenronHealOptions.STREAM_CODEC;
                }
            });

    /** Server-synced silver teleport swirl, arrival ring, afterimage and flash. */
    public static final Supplier<ParticleType<VoidTeleportOptions>> VOID_TELEPORT =
            PARTICLES.register("void_teleport", () -> new ParticleType<VoidTeleportOptions>(false) {
                @Override
                public MapCodec<VoidTeleportOptions> codec() {
                    return VoidTeleportOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, VoidTeleportOptions> streamCodec() {
                    return VoidTeleportOptions.STREAM_CODEC;
                }
            });

    /** Directional silver 3D pulse; only a visual snapshot, never a second projectile. */
    public static final Supplier<ParticleType<VoidPulseOptions>> VOID_PULSE =
            PARTICLES.register("void_pulse", () -> new ParticleType<VoidPulseOptions>(false) {
                @Override
                public MapCodec<VoidPulseOptions> codec() {
                    return VoidPulseOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, VoidPulseOptions> streamCodec() {
                    return VoidPulseOptions.STREAM_CODEC;
                }
            });

    /** Server-synchronized mesh snapshots for the virtual Abyss Strike slashes. */
    public static final Supplier<ParticleType<AbyssSlashOptions>> ABYSS_SLASH =
            PARTICLES.register("abyss_slash", () -> new ParticleType<AbyssSlashOptions>(false) {
                @Override
                public MapCodec<AbyssSlashOptions> codec() {
                    return AbyssSlashOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, AbyssSlashOptions> streamCodec() {
                    return AbyssSlashOptions.STREAM_CODEC;
                }
            });

    public static final Supplier<SimpleParticleType> ABYSS_SPARK =
            PARTICLES.register("abyss_spark", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> ABYSS_MIST =
            PARTICLES.register("abyss_mist", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> ABYSS_SHARD =
            PARTICLES.register("abyss_shard", () -> new SimpleParticleType(false));

    /** Violet/cyan charge, radial blast and eight-tick HP aura for ABYSS_NOVA only. */
    public static final Supplier<ParticleType<AbyssNovaOptions>> ABYSS_NOVA =
            PARTICLES.register("abyss_nova", () -> new ParticleType<AbyssNovaOptions>(false) {
                @Override
                public MapCodec<AbyssNovaOptions> codec() {
                    return AbyssNovaOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, AbyssNovaOptions> streamCodec() {
                    return AbyssNovaOptions.STREAM_CODEC;
                }
            });

    /** Teal/indigo inward vortex, synchronized pull tethers and short-range finisher. */
    public static final Supplier<ParticleType<VoidGraspOptions>> VOID_GRASP =
            PARTICLES.register("void_grasp", () -> new ParticleType<VoidGraspOptions>(false) {
                @Override
                public MapCodec<VoidGraspOptions> codec() {
                    return VoidGraspOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, VoidGraspOptions> streamCodec() {
                    return VoidGraspOptions.STREAM_CODEC;
                }
            });

    /** Crimson/violet throat restraint, ten lifesteal pulses and real throw impact. */
    public static final Supplier<ParticleType<ThroatGrabOptions>> THROAT_GRAB =
            PARTICLES.register("throat_grab", () -> new ParticleType<ThroatGrabOptions>(false) {
                @Override
                public MapCodec<ThroatGrabOptions> codec() {
                    return ThroatGrabOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, ThroatGrabOptions> streamCodec() {
                    return ThroatGrabOptions.STREAM_CODEC;
                }
            });

    /** Three locked amber/obsidian meteor warnings, descending cores and impacts. */
    public static final Supplier<ParticleType<DarkMeteorOptions>> DARK_METEOR =
            PARTICLES.register("dark_meteor", () -> new ParticleType<DarkMeteorOptions>(false) {
                @Override
                public MapCodec<DarkMeteorOptions> codec() {
                    return DarkMeteorOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, DarkMeteorOptions> streamCodec() {
                    return DarkMeteorOptions.STREAM_CODEC;
                }
            });

    /** One client-rendered singularity and a synchronized final shockwave. */
    public static final Supplier<ParticleType<BlackHoleOptions>> BLACK_HOLE =
            PARTICLES.register("black_hole", () -> new ParticleType<BlackHoleOptions>(false) {
                @Override
                public MapCodec<BlackHoleOptions> codec() {
                    return BlackHoleOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, BlackHoleOptions> streamCodec() {
                    return BlackHoleOptions.STREAM_CODEC;
                }
            });

    /** Magenta counter stacks, full-radius recoil, and the eight-tick HP ward. */
    public static final Supplier<ParticleType<CounterBurstOptions>> COUNTER_BURST =
            PARTICLES.register("counter_burst", () -> new ParticleType<CounterBurstOptions>(false) {
                @Override
                public MapCodec<CounterBurstOptions> codec() {
                    return CounterBurstOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, CounterBurstOptions> streamCodec() {
                    return CounterBurstOptions.STREAM_CODEC;
                }
            });

    /** One client mesh for the final 10-second charge and 64-block shockwave. */
    public static final Supplier<ParticleType<ShenronDeathWaveOptions>> SHENRON_DEATH_WAVE =
            PARTICLES.register("shenron_death_wave", () -> new ParticleType<ShenronDeathWaveOptions>(false) {
                @Override
                public MapCodec<ShenronDeathWaveOptions> codec() {
                    return ShenronDeathWaveOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, ShenronDeathWaveOptions> streamCodec() {
                    return ShenronDeathWaveOptions.STREAM_CODEC;
                }
            });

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

    /** Sapphire beam, energy sparks and impact bloom for SKY_LASERS only. */
    public static final Supplier<SimpleParticleType> SKY_LASER_BEAM =
            PARTICLES.register("sky_laser_beam", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> SKY_LASER_SPARK =
            PARTICLES.register("sky_laser_spark", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> SKY_LASER_IMPACT =
            PARTICLES.register("sky_laser_impact", () -> new SimpleParticleType(false));

    /** 15-block silver rune field and expanding shockwave for AREA_CURSE only. */
    public static final Supplier<ParticleType<AreaCurseOptions>> AREA_CURSE =
            PARTICLES.register("area_curse", () -> new ParticleType<AreaCurseOptions>(false) {
                @Override
                public MapCodec<AreaCurseOptions> codec() {
                    return AreaCurseOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, AreaCurseOptions> streamCodec() {
                    return AreaCurseOptions.STREAM_CODEC;
                }
            });

    /** Ghostly clone summoning circle, translucent forming shell and dispersing shards. */
    public static final Supplier<SimpleParticleType> SHADOW_CLONE_RING =
            PARTICLES.register("shadow_clone_ring", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> SHADOW_CLONE_VEIL =
            PARTICLES.register("shadow_clone_veil", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> SHADOW_CLONE_SHARD =
            PARTICLES.register("shadow_clone_shard", () -> new SimpleParticleType(false));

    /** Spectral-green Phase-3 summon, materialization and dissolve meshes. */
    public static final Supplier<ParticleType<Phase3CloneOptions>> PHASE3_CLONE =
            PARTICLES.register("phase3_clone", () -> new ParticleType<Phase3CloneOptions>(false) {
                @Override
                public MapCodec<Phase3CloneOptions> codec() {
                    return Phase3CloneOptions.MAP_CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, Phase3CloneOptions> streamCodec() {
                    return Phase3CloneOptions.STREAM_CODEC;
                }
            });

    /** Animated silver sparks and impact burst for GIANT_SWORD. */
    public static final Supplier<SimpleParticleType> SHENRON_SWORD_SPARK =
            PARTICLES.register("shenron_sword_spark", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> SHENRON_SWORD_IMPACT =
            PARTICLES.register("shenron_sword_impact", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
