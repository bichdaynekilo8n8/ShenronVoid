package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** One synchronized, purely cosmetic mesh per Counter Burst stage. */
public record CounterBurstOptions(int ownerId, int stage, int stack, float radius)
        implements ParticleOptions {
    public static final int STORED_HIT = 0;
    public static final int CHARGE = 1;
    public static final int IMPACT = 2;
    public static final int HP_PROTECTION = 3;

    public static final MapCodec<CounterBurstOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(CounterBurstOptions::ownerId),
                    Codec.INT.fieldOf("stage").forGetter(CounterBurstOptions::stage),
                    Codec.INT.fieldOf("stack").forGetter(CounterBurstOptions::stack),
                    Codec.FLOAT.fieldOf("radius").forGetter(CounterBurstOptions::radius)
            ).apply(instance, CounterBurstOptions::new));

    public static final StreamCodec<ByteBuf, CounterBurstOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.stage());
                buffer.writeInt(value.stack());
                buffer.writeFloat(value.radius());
            },
            buffer -> new CounterBurstOptions(buffer.readInt(), buffer.readInt(),
                    buffer.readInt(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.COUNTER_BURST.get();
    }
}
