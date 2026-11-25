package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** A single client-side mesh for each server-authoritative THROAT_GRAB phase. */
public record ThroatGrabOptions(int ownerId, int victimId, int stage)
        implements ParticleOptions {

    public static final int REACH = 0;
    public static final int HOLD = 1;
    public static final int SIPHON = 2;
    public static final int THROW = 3;
    public static final int IMPACT = 4;
    public static final int SIPHON_CLONE = 5;
    public static final int GROUND_IMPACT = 6;

    public static final MapCodec<ThroatGrabOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(ThroatGrabOptions::ownerId),
                    Codec.INT.fieldOf("victim_id").forGetter(ThroatGrabOptions::victimId),
                    Codec.INT.fieldOf("stage").forGetter(ThroatGrabOptions::stage)
            ).apply(instance, ThroatGrabOptions::new));

    public static final StreamCodec<ByteBuf, ThroatGrabOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, option) -> {
                buffer.writeInt(option.ownerId());
                buffer.writeInt(option.victimId());
                buffer.writeInt(option.stage());
            },
            buffer -> new ThroatGrabOptions(buffer.readInt(), buffer.readInt(), buffer.readInt()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.THROAT_GRAB.get();
    }
}
