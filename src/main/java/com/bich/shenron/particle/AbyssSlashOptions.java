package com.bich.shenron.particle;

import com.bich.shenron.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.StreamCodec;

/**
 * One short-lived visual snapshot of a server-controlled Abyss Strike slash.
 * Layers: 0 = bright crescent, 1 = soft outer halo, 2 = directional speed ribbon.
 * Roll is a per-projectile angle around the travel axis, shared by all layers.
 */
public record AbyssSlashOptions(float scale, float yaw, float pitch, float roll, int layer,
                               int ownerId, int visualId, int step)
        implements ParticleOptions {
    public static final int INHERITED_FLIGHT = 3, INHERITED_END = 4, INHERITED_HIT = 5,
            INHERITED_CAST = 6, INHERITED_CANCEL = 7;

    public AbyssSlashOptions(float scale, float yaw, float pitch, float roll, int layer) {
        this(scale, yaw, pitch, roll, layer, -1, 0, 0);
    }
    public static final MapCodec<AbyssSlashOptions> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Codec.FLOAT.fieldOf("scale").forGetter(AbyssSlashOptions::scale),
                    Codec.FLOAT.fieldOf("yaw").forGetter(AbyssSlashOptions::yaw),
                    Codec.FLOAT.fieldOf("pitch").forGetter(AbyssSlashOptions::pitch),
                    Codec.FLOAT.fieldOf("roll").forGetter(AbyssSlashOptions::roll),
                    Codec.INT.fieldOf("layer").forGetter(AbyssSlashOptions::layer),
                    Codec.INT.optionalFieldOf("owner_id", -1).forGetter(AbyssSlashOptions::ownerId),
                    Codec.INT.optionalFieldOf("visual_id", 0).forGetter(AbyssSlashOptions::visualId),
                    Codec.INT.optionalFieldOf("step", 0).forGetter(AbyssSlashOptions::step)
            ).apply(instance, AbyssSlashOptions::new));

    public static final StreamCodec<ByteBuf, AbyssSlashOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeFloat(value.scale());
                buffer.writeFloat(value.yaw());
                buffer.writeFloat(value.pitch());
                buffer.writeFloat(value.roll());
                buffer.writeInt(value.layer());
                buffer.writeInt(value.ownerId());
                buffer.writeInt(value.visualId());
                buffer.writeInt(value.step());
            },
            buffer -> new AbyssSlashOptions(buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readInt(),
                    buffer.readInt(), buffer.readInt(), buffer.readInt()));

    @Override
    public ParticleType<?> getType() {
        return ModParticles.ABYSS_SLASH.get();
    }
}
