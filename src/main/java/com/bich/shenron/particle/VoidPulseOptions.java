package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Compact orientation packet for a server-authoritative VOID_PULSE. */
public record VoidPulseOptions(float yaw, float pitch) implements ParticleOptions {
    public static final MapCodec<VoidPulseOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.FLOAT.fieldOf("yaw").forGetter(VoidPulseOptions::yaw),
                    Codec.FLOAT.fieldOf("pitch").forGetter(VoidPulseOptions::pitch)
            ).apply(instance, VoidPulseOptions::new));

    public static final StreamCodec<ByteBuf, VoidPulseOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, options) -> {
                buffer.writeFloat(options.yaw());
                buffer.writeFloat(options.pitch());
            },
            buffer -> new VoidPulseOptions(buffer.readFloat(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.VOID_PULSE.get();
    }
}
