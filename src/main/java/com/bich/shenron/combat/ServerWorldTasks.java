package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chunk tickets must not mutate DistanceManager from an entity unload callback.
 * MinecraftServer.execute() is insufficient: it may run immediately on the
 * server thread, or while a synchronous chunk load pumps the task executor.
 * Drain explicitly after ALL worlds have completed their tick instead.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ServerWorldTasks {
    private static final Map<ServerLevel, TickTaskQueue> PENDING = new ConcurrentHashMap<>();

    private ServerWorldTasks() { }

    public static void enqueue(ServerLevel level, Runnable action) {
        TickTaskQueue queue = PENDING.computeIfAbsent(level, ignored -> new TickTaskQueue());
        queue.add(() -> {
            if (PENDING.get(level) == queue
                    && level.getServer().getLevel(level.dimension()) == level) action.run();
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterServerTick(ServerTickEvent.Post event) {
        // Freeze every world's batch BEFORE invoking any callback. A task that
        // schedules more work (even in another dimension) waits until next tick.
        List<Runnable> batch = new ArrayList<>();
        for (Map.Entry<ServerLevel, TickTaskQueue> entry : List.copyOf(PENDING.entrySet())) {
            if (entry.getKey().getServer() == event.getServer())
                batch.addAll(entry.getValue().takeBatch());
        }
        for (Runnable action : batch) action.run();
    }

    @SubscribeEvent
    public static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PENDING.remove(level);
    }

    @SubscribeEvent
    public static void serverStopped(ServerStoppedEvent event) {
        PENDING.keySet().removeIf(level -> level.getServer() == event.getServer());
    }
}
