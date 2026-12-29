package com.bich.shenron.odm;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class ODMResourceCaps {
    public static final ThreadLocal<Boolean> INTERNAL_MOVE = ThreadLocal.withInitial(() -> false);
    private ODMResourceCaps() {}

    public static int room(Inventory inventory, ItemStack incoming, ItemStack outgoing) {
        int cap = capacity(incoming);
        if (cap == 0 || inventory.player.isCreative() || inventory.player.isSpectator()) return Integer.MAX_VALUE;
        boolean enabled = inventory.player.level().isClientSide() ? ODMClient.realisticResources() : ODMConfig.REALISTIC_RESOURCES.get();
        if (!enabled) return Integer.MAX_VALUE;
        int used = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack current = inventory.getItem(i);
            if (capacity(current) == cap) used += current.getCount();
        }
        if (capacity(outgoing) == cap) used -= outgoing.getCount();
        return Math.max(0, cap - used);
    }

    private static int capacity(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.getItem() instanceof GasCanisterItem) return 2;
        return stack.getItem() instanceof BladeComponentItem || BladeItem.isLoaded(stack) ? 4 : 0;
    }
}
