package com.bich.shenron.temporal;

import net.minecraft.world.entity.Entity;

/** Delay absolute entity timers by skipped ticks; never rewrites Level#getGameTime or global time. */
public final class TemporalEntityTime {
    private static final String OFFSET="ShenronTemporalSkippedTicks", FRAME="ShenronTemporalSkippedFrame";
    private TemporalEntityTime() { }
    public static long time(Entity entity) {
        long offset=entity instanceof TemporalClockOwner clock?clock.temporalOffset():entity.getPersistentData().getLong(OFFSET);
        return entity.level().getGameTime()-offset;
    }
    public static void skipped(Entity entity) {
        long now=entity.level().getGameTime();
        var data=entity.getPersistentData();
        if(data.contains(FRAME)&&data.getLong(FRAME)==now)return;
        data.putLong(FRAME,now);
        long offset=entity instanceof TemporalClockOwner clock?clock.temporalOffset():data.getLong(OFFSET);
        if(offset<Long.MAX_VALUE)offset++;
        data.putLong(OFFSET,offset);
        if(entity instanceof TemporalClockOwner clock)clock.temporalOffset(offset);
    }
}
