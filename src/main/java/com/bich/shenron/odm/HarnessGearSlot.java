package com.bich.shenron.odm;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class HarnessGearSlot extends Slot {
   private final Player player;

   public HarnessGearSlot(Container container, int index, int x, int y, Player player) {
      super(container, index, x, y);
      this.player = player;
   }

   public boolean mayPlace(ItemStack stack) {
      return isActive() && OdmHarness.isGear(stack);
   }

   public boolean mayPickup(Player who) {
      return who == this.player && isActive();
   }

   public boolean isActive() {
      return OdmHarness.hasHarness(this.player);
   }

   public int getMaxStackSize() {
      return 1;
   }
}
