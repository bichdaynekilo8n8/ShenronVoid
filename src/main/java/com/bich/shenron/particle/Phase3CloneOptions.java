package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** One lightweight, server-synchronized visual packet per Phase-3 clone stage. */
public record Phase3CloneOptions(int entityId, int stage) implements ParticleOptions {
    public static final int CHARGE = 0;
    public static final int MATERIALIZE = 1;
    public static final int DISSOLVE = 2;

    public static final MapCodec<Phase3CloneOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("entity_id").forGetter(Phase3CloneOptions::entityId),
                    Codec.INT.fieldOf("stage").forGetter(Phase3CloneOptions::stage)
            ).apply(instance, Phase3CloneOptions::new));

    public static final StreamCodec<ByteBuf, Phase3CloneOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.entityId());
                buffer.writeInt(value.stage());
            },
            buffer -> new Phase3CloneOptions(buffer.readInt(), buffer.readInt()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.PHASE3_CLONE.get();
    }
}
