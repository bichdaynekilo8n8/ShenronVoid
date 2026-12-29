package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.HarnessGearSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public abstract class InventoryScreenHarnessSlotMixin extends AbstractContainerScreen<InventoryMenu> {
   private static final ResourceLocation BICHSAN_INVENTORY_TEXTURE = ResourceLocation.withDefaultNamespace("textures/gui/container/inventory.png");

   protected InventoryScreenHarnessSlotMixin(InventoryMenu menu, Inventory playerInventory, Component title) {
      super(menu, playerInventory, title);
   }

   @Inject(method = "renderBg", at = @At("TAIL"))
   private void bichsan_drawHarnessSlotFrame(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY, CallbackInfo ci) {
      for (Slot slot : ((InventoryMenu)this.menu).slots) {
         if (slot instanceof HarnessGearSlot && slot.isActive()) {
            guiGraphics.blit(BICHSAN_INVENTORY_TEXTURE, this.leftPos + slot.x - 1, this.topPos + slot.y - 1, 76, 61, 18, 18);
         }
      }
   }
}
