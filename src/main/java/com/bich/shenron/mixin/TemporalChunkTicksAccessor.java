package com.bich.shenron.mixin;

import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Queue;

@Mixin(LevelChunkTicks.class)
public interface TemporalChunkTicksAccessor {
    // Generic type is erased at runtime; wildcard capture keeps queue access type-safe.
    @Accessor("tickQueue") Queue<ScheduledTick<?>> shenron$queue();
}
