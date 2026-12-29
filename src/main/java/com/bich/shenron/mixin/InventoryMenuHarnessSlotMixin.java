package com.bich.shenron.mixin;

import com.bich.shenron.odm.HarnessGearContainer;
import com.bich.shenron.odm.HarnessGearSlot;
import com.bich.shenron.odm.OdmHarness;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(InventoryMenu.class)
public abstract class InventoryMenuHarnessSlotMixin {
   @Inject(method = "<init>", at = @At("TAIL"))
   private void bichsan_addHarnessSlot(Inventory inventory, boolean active, Player owner, CallbackInfo ci) {
      ((AbstractContainerMenuInvoker)this).bichsan$addSlot(new HarnessGearSlot(new HarnessGearContainer(owner), 0, 77, 44, owner));
   }

   @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
   private void shenronvoid_quickMoveGear(Player owner, int index, CallbackInfoReturnable<ItemStack> result) {
      if (index < 9 || index > 45) return;
      var menu = (InventoryMenu)(Object)this;
      var from = menu.getSlot(index);
      if (!OdmHarness.isGear(from.getItem()) || !from.mayPickup(owner)) return;
      for (var slot : menu.slots) {
         if (slot instanceof HarnessGearSlot && !slot.hasItem() && slot.mayPlace(from.getItem())) {
            ItemStack moved = from.remove(1);
            slot.setByPlayer(moved);
            from.onTake(owner, moved);
            result.setReturnValue(moved.copy());
            return;
         }
      }
   }
}
