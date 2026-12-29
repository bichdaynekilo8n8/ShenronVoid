package com.bich.shenron.mixin;

import com.bich.shenron.odm.ODMResourceCaps;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slot.class)
abstract class ODMResourceSlotMixin {
    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void shenron$canInsertResource(ItemStack stack, CallbackInfoReturnable<Boolean> result) {
        Slot slot = (Slot) (Object) this;
        if (!ODMResourceCaps.INTERNAL_MOVE.get() && slot.container instanceof Inventory inventory
                && slot.getItem().isEmpty() && ODMResourceCaps.room(inventory, stack, ItemStack.EMPTY) == 0) {
            result.setReturnValue(false);
        }
    }

    @Inject(method = "getMaxStackSize(Lnet/minecraft/world/item/ItemStack;)I", at = @At("RETURN"), cancellable = true)
    private void shenron$capResourceCount(ItemStack stack, CallbackInfoReturnable<Integer> result) {
        Slot slot = (Slot) (Object) this;
        if (!ODMResourceCaps.INTERNAL_MOVE.get() && slot.container instanceof Inventory inventory) {
            int room = ODMResourceCaps.room(inventory, stack, slot.getItem());
            if (room == Integer.MAX_VALUE) return;
            int existing = ItemStack.isSameItemSameComponents(slot.getItem(), stack) ? slot.getItem().getCount() : 0;
            result.setReturnValue(Math.max(existing, Math.min(room, result.getReturnValueI())));
        }
    }
}
