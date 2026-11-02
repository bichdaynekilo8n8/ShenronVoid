package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Synchronization only; damage and gravitational pull stay server-side. */
public record BlackHoleOptions(int stage) implements ParticleOptions {
    public static final int ACTIVE = 0;
    public static final int DETONATION = 1;

    public static final MapCodec<BlackHoleOptions> MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.fieldOf("stage").forGetter(BlackHoleOptions::stage)
            ).apply(instance, BlackHoleOptions::new));

    public static final StreamCodec<ByteBuf, BlackHoleOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, options) -> buffer.writeInt(options.stage()),
            buffer -> new BlackHoleOptions(buffer.readInt()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.BLACK_HOLE.get();
    }
}
