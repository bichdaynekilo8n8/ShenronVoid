package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Cosmetic-only, position-based silver teleport VFX. No entity or combat state. */
public record VoidTeleportOptions(int style, float radius, float height) implements ParticleOptions {
    public static final int DEPARTURE = 0;
    public static final int ARRIVAL_RING = 1;
    public static final int AFTERIMAGE = 2;
    public static final int RIBBON = 3;
    public static final int FINISH_FLASH = 4;

    public static final MapCodec<VoidTeleportOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.INT.fieldOf("style").forGetter(VoidTeleportOptions::style),
                    Codec.FLOAT.fieldOf("radius").forGetter(VoidTeleportOptions::radius),
                    Codec.FLOAT.fieldOf("height").forGetter(VoidTeleportOptions::height)
            ).apply(instance, VoidTeleportOptions::new));

    public static final StreamCodec<ByteBuf, VoidTeleportOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeInt(value.style());
                buffer.writeFloat(value.radius());
                buffer.writeFloat(value.height());
            },
            buffer -> new VoidTeleportOptions(buffer.readInt(), buffer.readFloat(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.VOID_TELEPORT.get();
    }
}
