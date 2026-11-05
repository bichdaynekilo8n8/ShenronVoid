package com.bich.shenron.temporal;

import net.minecraft.world.level.Level;

/** Implemented by LevelTicks mixin; shifts remaining delays without losing/duplicating scheduled work. */
public interface TemporalTickQueues {
    void shenron$delay(Level level);
}
