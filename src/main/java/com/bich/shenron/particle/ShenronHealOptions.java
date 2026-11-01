package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Small network payload for the cosmetic ring/burst, tracked by boss entity id. */
public record ShenronHealOptions(int ownerId, int style, int delay) implements ParticleOptions {
    public static final MapCodec<ShenronHealOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(ShenronHealOptions::ownerId),
                    Codec.INT.fieldOf("style").forGetter(ShenronHealOptions::style),
                    Codec.INT.fieldOf("delay").forGetter(ShenronHealOptions::delay)
            ).apply(instance, ShenronHealOptions::new));

    public static final StreamCodec<ByteBuf, ShenronHealOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.style());
                buffer.writeInt(value.delay());
            },
            buffer -> new ShenronHealOptions(buffer.readInt(), buffer.readInt(), buffer.readInt()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.PHASE1_HEAL.get();
    }
}
