package com.bich.shenron.odm;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class HarnessGearContainer implements Container {
   private final Player player;

   public HarnessGearContainer(Player player) {
      this.player = player;
   }

   public int getContainerSize() {
      return 1;
   }

   public boolean isEmpty() {
      return OdmHarness.getGear(this.player).isEmpty();
   }

   public ItemStack getItem(int slot) {
      return OdmHarness.getGear(this.player);
   }

   public ItemStack removeItem(int slot, int amount) {
      ItemStack gear = OdmHarness.getGear(this.player);
      if (gear.isEmpty()) {
         return ItemStack.EMPTY;
      }

      OdmHarness.replaceGear(this.player, ItemStack.EMPTY);
      return gear;
   }

   public ItemStack removeItemNoUpdate(int slot) {
      return this.removeItem(slot, 1);
   }

   public void setItem(int slot, ItemStack stack) {
      OdmHarness.replaceGear(this.player, stack);
   }

   public int getMaxStackSize() {
      return 1;
   }

   public void setChanged() {
   }

   public boolean stillValid(Player who) {
      return who == this.player && OdmHarness.hasHarness(who);
   }

   public void clearContent() {
      OdmHarness.replaceGear(this.player, ItemStack.EMPTY);
   }
}
