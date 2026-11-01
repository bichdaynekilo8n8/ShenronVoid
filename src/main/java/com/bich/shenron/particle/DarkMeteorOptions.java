package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Three visual stages anchored to a server-locked DARK_METEOR position. */
public record DarkMeteorOptions(int stage, int slot, float radius)
        implements ParticleOptions {
    public static final int WARNING = 0;
    public static final int FALLING = 1;
    public static final int IMPACT = 2;

    public static final MapCodec<DarkMeteorOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("stage").forGetter(DarkMeteorOptions::stage),
                    Codec.INT.fieldOf("slot").forGetter(DarkMeteorOptions::slot),
                    Codec.FLOAT.fieldOf("radius").forGetter(DarkMeteorOptions::radius)
            ).apply(instance, DarkMeteorOptions::new));

    public static final StreamCodec<ByteBuf, DarkMeteorOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.stage());
                buffer.writeInt(value.slot());
                buffer.writeFloat(value.radius());
            },
            buffer -> new DarkMeteorOptions(buffer.readInt(), buffer.readInt(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.DARK_METEOR.get();
    }
}
