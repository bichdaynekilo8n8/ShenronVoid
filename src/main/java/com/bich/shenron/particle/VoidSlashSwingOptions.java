package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/** Position is carried by sendParticles; these values orient the swing plane. */
public record VoidSlashSwingOptions(float scale, float yaw, float pitch) implements ParticleOptions {
    public static final MapCodec<VoidSlashSwingOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.FLOAT.fieldOf("scale").forGetter(VoidSlashSwingOptions::scale),
                    Codec.FLOAT.fieldOf("yaw").forGetter(VoidSlashSwingOptions::yaw),
                    Codec.FLOAT.fieldOf("pitch").forGetter(VoidSlashSwingOptions::pitch)
            ).apply(instance, VoidSlashSwingOptions::new));

    public static final StreamCodec<ByteBuf, VoidSlashSwingOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, options) -> {
                buffer.writeFloat(options.scale());
                buffer.writeFloat(options.yaw());
                buffer.writeFloat(options.pitch());
            },
            buffer -> new VoidSlashSwingOptions(buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.VOID_SLASH_SWING.get();
    }
}
