package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** A single synchronized visual for a Nova stage; damage remains server-side. */
public record AbyssNovaOptions(int ownerId, int style, float radius) implements ParticleOptions {
    public static final int CHARGE = 0;
    public static final int NORMAL = 1;
    public static final int COMBO = 2;
    public static final int RAGE_COMBO = 3;
    public static final int HP_PROTECTION = 4;

    public static final MapCodec<AbyssNovaOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("owner_id").forGetter(AbyssNovaOptions::ownerId),
                    Codec.INT.fieldOf("style").forGetter(AbyssNovaOptions::style),
                    Codec.FLOAT.fieldOf("radius").forGetter(AbyssNovaOptions::radius)
            ).apply(instance, AbyssNovaOptions::new));

    public static final StreamCodec<ByteBuf, AbyssNovaOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.style());
                buffer.writeFloat(value.radius());
            },
            buffer -> new AbyssNovaOptions(buffer.readInt(), buffer.readInt(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.ABYSS_NOVA.get();
    }
}
