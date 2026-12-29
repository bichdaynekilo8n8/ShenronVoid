package com.bich.shenron.mixin;

import com.bich.shenron.odm.ODMResourceCaps;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AbstractContainerMenu.class)
abstract class ODMResourceMenuMixin {
    @WrapMethod(method = "doClick")
    private void shenron$capResourceSwaps(int slotId, int button, ClickType type, Player player, Operation<Void> original) {
        var menu = (AbstractContainerMenu) (Object) this;
        if (slotId < 0 || slotId >= menu.slots.size()) {
            original.call(slotId, button, type, player);
            return;
        }
        Slot slot = menu.getSlot(slotId);
        var inventory = player.getInventory();
        boolean inventorySlot = slot.container == inventory;
        boolean swap = type == ClickType.SWAP && (button >= 0 && button < 9 || button == 40);
        if (swap && !inventorySlot && slot.hasItem()
                && ODMResourceCaps.room(inventory, slot.getItem(), inventory.getItem(button)) < slot.getItem().getCount()) return;
        boolean internal = inventorySlot && (type == ClickType.QUICK_MOVE || swap);
        boolean previous = ODMResourceCaps.INTERNAL_MOVE.get();
        ODMResourceCaps.INTERNAL_MOVE.set(internal);
        try {
            original.call(slotId, button, type, player);
        } finally {
            ODMResourceCaps.INTERNAL_MOVE.set(previous);
        }
    }
}
