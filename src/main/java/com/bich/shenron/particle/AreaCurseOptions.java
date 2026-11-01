package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Only the owner, animation style and visible radius are transmitted. */
public record AreaCurseOptions(int ownerId, int style, float radius) implements ParticleOptions {
    public static final MapCodec<AreaCurseOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(AreaCurseOptions::ownerId),
                    Codec.INT.fieldOf("style").forGetter(AreaCurseOptions::style),
                    Codec.FLOAT.fieldOf("radius").forGetter(AreaCurseOptions::radius)
            ).apply(instance, AreaCurseOptions::new));

    public static final StreamCodec<ByteBuf, AreaCurseOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.style());
                buffer.writeFloat(value.radius());
            },
            buffer -> new AreaCurseOptions(buffer.readInt(), buffer.readInt(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.AREA_CURSE.get();
    }
}
