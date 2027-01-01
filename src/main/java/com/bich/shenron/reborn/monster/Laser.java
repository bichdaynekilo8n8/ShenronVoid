package com.bich.shenron.reborn.monster;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

public record Laser(int stage, Vec3 origin, Vec3 end) {
   public static final Laser NONE = new Laser(0, Vec3.ZERO, Vec3.ZERO);
   public static final StreamCodec<ByteBuf, Laser> STREAM_CODEC = StreamCodec.of(
         (buf, laser) -> {
            buf.writeByte(laser.stage);
            write(buf, laser.origin);
            write(buf, laser.end);
         }, buf -> new Laser(buf.readUnsignedByte(), read(buf), read(buf)));

   private static void write(ByteBuf buf, Vec3 point) {
      buf.writeDouble(point.x);
      buf.writeDouble(point.y);
      buf.writeDouble(point.z);
   }

   private static Vec3 read(ByteBuf buf) {
      return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
   }
}
