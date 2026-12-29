package com.bich.shenron.reborn.monster;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

public record Laser(int stage, double x, double y, double z) {
   public static final Laser NONE = new Laser(0, 0.0, 0.0, 0.0);
   public static final StreamCodec<ByteBuf, Laser> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, Laser::stage, ByteBufCodecs.DOUBLE, Laser::x, ByteBufCodecs.DOUBLE, Laser::y, ByteBufCodecs.DOUBLE, Laser::z, Laser::new
   );

   public Vec3 end() {
      return new Vec3(this.x, this.y, this.z);
   }
}
