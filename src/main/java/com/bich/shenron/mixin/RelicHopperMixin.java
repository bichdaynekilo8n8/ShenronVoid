package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.RealityFracture;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
abstract class RelicHopperMixin {
    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void shenron$keepRelicInWorld(Container container, ItemEntity drop, CallbackInfoReturnable<Boolean> ci) {
        if (RealityFracture.isRelic(drop.getItem())) ci.setReturnValue(false);
    }
}
