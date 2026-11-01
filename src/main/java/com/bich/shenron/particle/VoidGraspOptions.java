package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Cosmetic, server-synchronized stages for VOID_GRASP; never applies force or damage. */
public record VoidGraspOptions(int ownerId, int sourceId, int style, float radius)
        implements ParticleOptions {
    public static final int CHARGE = 0;
    public static final int PULL_PULSE = 1;
    public static final int IMPACT = 2;
    public static final int TETHER = 3;

    public static final MapCodec<VoidGraspOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(VoidGraspOptions::ownerId),
                    Codec.INT.fieldOf("source_id").forGetter(VoidGraspOptions::sourceId),
                    Codec.INT.fieldOf("style").forGetter(VoidGraspOptions::style),
                    Codec.FLOAT.fieldOf("radius").forGetter(VoidGraspOptions::radius)
            ).apply(instance, VoidGraspOptions::new));

    public static final StreamCodec<ByteBuf, VoidGraspOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.sourceId());
                buffer.writeInt(value.style());
                buffer.writeFloat(value.radius());
            },
            buffer -> new VoidGraspOptions(buffer.readInt(), buffer.readInt(),
                    buffer.readInt(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.VOID_GRASP.get();
    }
}
