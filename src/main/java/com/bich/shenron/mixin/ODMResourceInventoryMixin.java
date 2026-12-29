package com.bich.shenron.mixin;

import com.bich.shenron.odm.ODMResourceCaps;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Inventory.class)
abstract class ODMResourceInventoryMixin {
    @WrapMethod(method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V")
    private void shenron$returnResourceWithoutLoss(ItemStack stack, boolean sendPacket, Operation<Void> original) {
        Inventory inventory = (Inventory) (Object) this;
        int room = ODMResourceCaps.room(inventory, stack, ItemStack.EMPTY);
        if (room < stack.getCount()) inventory.player.drop(stack.split(stack.getCount() - room), false);
        original.call(stack, sendPacket);
    }

    @WrapMethod(method = "add(ILnet/minecraft/world/item/ItemStack;)Z")
    private boolean shenron$capODMResources(int slot, ItemStack stack, Operation<Boolean> original) {
        int room = ODMResourceCaps.room((Inventory) (Object) this, stack, ItemStack.EMPTY);
        if (room >= stack.getCount()) return original.call(slot, stack);
        if (room == 0) return false;
        int surplus = stack.getCount() - room;
        stack.setCount(room);
        try {
            original.call(slot, stack);
        } finally {
            stack.grow(surplus);
        }
        return false;
    }
}
