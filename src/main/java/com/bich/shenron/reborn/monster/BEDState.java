package com.bich.shenron.reborn.monster;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record BEDState(String action, long start) {
   public static final StreamCodec<ByteBuf, BEDState> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.STRING_UTF8, BEDState::action, ByteBufCodecs.VAR_LONG, BEDState::start, BEDState::new
   );

   public boolean playing(String action, long now, long durationTicks) {
      return this.action.equals(action) && now >= this.start && now - this.start < durationTicks;
   }
}
