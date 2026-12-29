package com.bich.shenron.odm;

import net.minecraft.world.entity.player.Player;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class TorpedoHitbox {
    private static final Set<Player> SMALL = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private TorpedoHitbox() {}
    public static boolean isSmall(Player player) { return SMALL.contains(player); }
    static void set(Player player, boolean enabled) {
        boolean changed = enabled ? SMALL.add(player) : SMALL.remove(player);
        if (changed) player.refreshDimensions();
    }
    static void clearClient() {
        synchronized (SMALL) {
            for (Player player : SMALL.stream().filter(p -> p.level().isClientSide()).toList()) set(player, false);
        }
    }
}
