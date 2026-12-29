package com.bich.shenron.mixin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerMenu.class)
interface AbstractContainerMenuInvoker {
    @Invoker("addSlot")
    Slot bichsan$addSlot(Slot slot);
}
