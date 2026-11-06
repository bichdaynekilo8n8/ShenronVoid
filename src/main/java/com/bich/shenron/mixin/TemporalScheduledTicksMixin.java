package com.bich.shenron.mixin;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.temporal.TemporalTickQueues;
import com.bich.shenron.temporal.TemporalClock;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import java.util.ArrayList;

@Mixin(LevelTicks.class)
public abstract class TemporalScheduledTicksMixin<T> implements TemporalTickQueues {
    @Unique private static boolean shenron$queueLogged;
    @Shadow @Final private Long2ObjectMap<LevelChunkTicks<T>> allContainers;
    @Shadow @Final private Long2LongMap nextTickForContainer;

    @Override
    public void shenron$delay(Level level) {
        if (!TemporalDominion.hasField(level)) return;
        if (TemporalClock.advances(level.getGameTime())
                && !com.bich.shenron.temporal.TemporalDomain.hasField(level)) return;
        for (long key : TemporalDominion.chunks(level)) {
            LevelChunkTicks<T> container = allContainers.get(key);
            if (container == null) continue; // Never load a chunk for the field.
            var queue = ((TemporalChunkTicksAccessor<T>) container).shenron$queue();
            if (queue.isEmpty()) continue;
            boolean changed = false;
            var replacement = new ArrayList<ScheduledTick<T>>(queue.size());
            for (ScheduledTick<T> tick : queue) {
                if (TemporalDominion.frozen(level, tick.pos())) {
                    // Preserve priority, insertion order and uniqueness by (type, position).
                    replacement.add(new ScheduledTick<>(tick.type(), tick.pos(),
                            tick.triggerTick() + 1, tick.priority(), tick.subTickOrder()));
                    changed = true;
                } else replacement.add(tick);
            }
            if (changed) {
                if (!shenron$queueLogged) {
                    shenron$queueLogged = true;
                    ShenronMod.LOGGER.debug("[P0/Mixin] LevelTicks scheduled queue delay hook active");
                }
                queue.clear();
                queue.addAll(replacement);
                nextTickForContainer.put(key, queue.peek().triggerTick());
            }
        }
    }
}
