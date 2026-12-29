package com.bich.shenron.mixin;

import com.bich.shenron.odm.TorpedoHitbox;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class ODMTorpedoDimensionsMixin {
    @Inject(method = "getDefaultDimensions", at = @At("RETURN"), cancellable = true)
    private void shenron$odm$torpedoDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> ci) {
        if (pose == Pose.STANDING && TorpedoHitbox.isSmall((Player) (Object) this))
            ci.setReturnValue(ci.getReturnValue().scale(1, 0.45F));
    }
}
