package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.RealityFracture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class RelicMenuMixin {
    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void shenron$keepRelicInPlayerCustody(int slotId, int button, ClickType type, Player player, CallbackInfo ci) {
        var menu = (AbstractContainerMenu) (Object) this;
        var cursor = menu.getCarried();
        if ((type == ClickType.QUICK_CRAFT || slotId == -999 && type == ClickType.PICKUP) && RealityFracture.isRelic(cursor)) {
            ci.cancel();
            return;
        }
        if (slotId < 0 || slotId >= menu.slots.size()) return;
        var slot = menu.getSlot(slotId);
        var inventory = player.getInventory();
        boolean playerSlot = slot.container == inventory;
        ItemStack moving = type == ClickType.SWAP && (button >= 0 && button < 9 || button == 40)
                ? inventory.getItem(button) : cursor;
        if ((!playerSlot && RealityFracture.isRelic(moving))
                || (type == ClickType.QUICK_MOVE || type == ClickType.CLONE || type == ClickType.THROW)
                && RealityFracture.isRelic(slot.getItem())) ci.cancel();
    }
}
