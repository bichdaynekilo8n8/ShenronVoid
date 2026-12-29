package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** A single synchronized client mesh for either death charge or final wave. */
public record ShenronDeathWaveOptions(int ownerId, int stage, int duration,
                                      float startingRadius, float endingRadius)
        implements ParticleOptions {
    public static final int CHARGE = 0;
    public static final int SHOCKWAVE = 1;
    public static final int ANNIHILATION_CHARGE = 2;
    public static final int ANNIHILATION_WAVE = 3;

    public static final MapCodec<ShenronDeathWaveOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(ShenronDeathWaveOptions::ownerId),
                    Codec.INT.fieldOf("stage").forGetter(ShenronDeathWaveOptions::stage),
                    Codec.INT.fieldOf("duration").forGetter(ShenronDeathWaveOptions::duration),
                    Codec.FLOAT.fieldOf("starting_radius").forGetter(ShenronDeathWaveOptions::startingRadius),
                    Codec.FLOAT.fieldOf("ending_radius").forGetter(ShenronDeathWaveOptions::endingRadius)
            ).apply(instance, ShenronDeathWaveOptions::new));

    public static final StreamCodec<ByteBuf, ShenronDeathWaveOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.stage());
                buffer.writeInt(value.duration());
                buffer.writeFloat(value.startingRadius());
                buffer.writeFloat(value.endingRadius());
            },
            buffer -> new ShenronDeathWaveOptions(buffer.readInt(), buffer.readInt(),
                    buffer.readInt(), buffer.readFloat(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.SHENRON_DEATH_WAVE.get();
    }
}
