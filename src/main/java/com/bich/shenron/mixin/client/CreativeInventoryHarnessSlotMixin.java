package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.HarnessGearContainer;
import com.bich.shenron.odm.HarnessGearSlot;
import com.bich.shenron.odm.network.SetHarnessGearPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.CreativeModeTab.Type;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.ItemPickerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeInventoryHarnessSlotMixin extends AbstractContainerScreen<ItemPickerMenu> {
   private static final ResourceLocation BICHSAN_TAB_TEXTURE = ResourceLocation.withDefaultNamespace("textures/gui/container/creative_inventory/tab_inventory.png");

   private CreativeInventoryHarnessSlotMixin() {
      super(null, null, null);
   }

   @Inject(method = "selectTab", at = @At("TAIL"))
   private void bichsan_placeHarnessSlot(CreativeModeTab tab, CallbackInfo ci) {
      LocalPlayer player = this.minecraft == null ? null : this.minecraft.player;
      if (player != null) {
         ((ItemPickerMenu)this.menu)
            .slots
            .removeIf(
               slotx -> slotx instanceof HarnessGearSlot
                  || slotx instanceof CreativeSlotWrapperAccessor wrapper && wrapper.bichsan$getTarget() instanceof HarnessGearSlot
            );
         if (tab.getType() == Type.INVENTORY) {
            int menuIndex = -1;

            for (Slot slot : player.inventoryMenu.slots) {
               if (slot instanceof HarnessGearSlot) {
                  menuIndex = slot.index;
                  break;
               }
            }

            if (menuIndex >= 0) {
               HarnessGearSlot harnessSlot = new HarnessGearSlot(new HarnessGearContainer(player), 0, 126, 6, player);
               harnessSlot.index = menuIndex;
               ((ItemPickerMenu)this.menu).slots.add(Math.min(menuIndex, ((ItemPickerMenu)this.menu).slots.size()), harnessSlot);
            }
         }
      }
   }

   @Inject(method = "renderBg", at = @At("TAIL"))
   private void bichsan_drawHarnessSlotFrame(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY, CallbackInfo ci) {
      for (Slot slot : ((ItemPickerMenu)this.menu).slots) {
         if (slot instanceof HarnessGearSlot && slot.isActive()) {
            guiGraphics.blit(BICHSAN_TAB_TEXTURE, this.leftPos + slot.x - 1, this.topPos + slot.y - 1, 53, 5, 18, 18);
         }
      }
   }

   @Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
   private void bichsan_clickHarnessSlot(Slot slot, int slotId, int button, ClickType type, CallbackInfo ci) {
      if (slot instanceof HarnessGearSlot) {
         ci.cancel();
         LocalPlayer player = this.minecraft == null ? null : this.minecraft.player;
         if (player != null && slot.isActive()) {
            if (type == ClickType.SWAP) {
               PacketDistributor.sendToServer(new SetHarnessGearPayload(button));
            } else if (type == ClickType.QUICK_MOVE || type == ClickType.PICKUP && this.menu.getCarried().isEmpty()) {
               PacketDistributor.sendToServer(new SetHarnessGearPayload(SetHarnessGearPayload.TAKE_TO_INVENTORY));
            } else if (type == ClickType.PICKUP) {
               player.displayClientMessage(Component.translatable("odm.shenronvoid.creative_gear_swap"), true);
            }
         }
      }
   }
}
