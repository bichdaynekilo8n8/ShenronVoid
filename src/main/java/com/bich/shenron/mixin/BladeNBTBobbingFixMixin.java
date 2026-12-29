package com.bich.shenron.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.bich.shenron.odm.BladeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandRenderer.class)
public abstract class BladeNBTBobbingFixMixin {
   @Shadow
   private ItemStack mainHandItem;
   @Shadow
   private ItemStack offHandItem;

   @WrapOperation(
      method = "tick",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;matches(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z")
   )
   private boolean preventBladeBobbing(ItemStack stack1, ItemStack stack2, Operation<Boolean> original) {
      return stack1.getItem() instanceof BladeItem && stack2.getItem() instanceof BladeItem
         ? true
         : (Boolean)original.call(new Object[]{stack1, stack2});
   }
}
