package com.bich.shenron.reborn.monster;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record Phase2(boolean active, long transitionEnd, boolean orbOut, boolean phase3, long phase3End) {
   public static final Phase2 NONE = new Phase2(false, 0L, false, false, 0L);
   public static final MapCodec<Phase2> CODEC = RecordCodecBuilder.mapCodec(
      i -> i.group(
            Codec.BOOL.fieldOf("active").forGetter(Phase2::active),
            Codec.LONG.fieldOf("transition_end").forGetter(Phase2::transitionEnd),
            Codec.BOOL.optionalFieldOf("phase3", false).forGetter(Phase2::phase3),
            Codec.LONG.optionalFieldOf("phase3_end", 0L).forGetter(Phase2::phase3End)
         )
         .apply(i, (active, end, phase3, phase3End) -> new Phase2(active, end, false, phase3, phase3End))
   );
   public static final StreamCodec<ByteBuf, Phase2> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.BOOL,
      Phase2::active,
      ByteBufCodecs.VAR_LONG,
      Phase2::transitionEnd,
      ByteBufCodecs.BOOL,
      Phase2::orbOut,
      ByteBufCodecs.BOOL,
      Phase2::phase3,
      ByteBufCodecs.VAR_LONG,
      Phase2::phase3End,
      Phase2::new
   );

   public Phase2 withTransitionEnd(long end) {
      return new Phase2(this.active, end, this.orbOut, this.phase3, this.phase3End);
   }

   public Phase2 withOrbOut(boolean out) {
      return new Phase2(this.active, this.transitionEnd, out, this.phase3, this.phase3End);
   }

   public Phase2 withPhase3(boolean phase3, long end) {
      return new Phase2(this.active, this.transitionEnd, this.orbOut, phase3, end);
   }
}
