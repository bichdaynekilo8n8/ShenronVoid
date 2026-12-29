package com.bich.shenron.mixin;

import com.bich.shenron.odm.BladeItem;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class BladeSwingMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("HEAD"), cancellable = true)
    private void shenron$odm$skipEmptyGripSwing(InteractionHand hand, boolean fromServer, CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer player && player.getItemInHand(hand).getItem() instanceof BladeItem
                && BladeItem.edge(player.getItemInHand(hand)) == 0) ci.cancel();
    }
}
