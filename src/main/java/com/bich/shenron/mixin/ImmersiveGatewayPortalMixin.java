package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.UnknownGateway;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "qouteall.imm_ptl.core.portal.Portal", remap = false)
abstract class ImmersiveGatewayPortalMixin {
    @Shadow public String portalTag;

    @Inject(method = "canTeleportEntity", at = @At("RETURN"), cancellable = true)
    private void shenronGatewayEligibility(Entity traveler, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && UnknownGateway.immersiveTag(portalTag)
                && !UnknownGateway.immersiveEligible((Entity) (Object) this, traveler)) cir.setReturnValue(false);
    }

    @Inject(method = "onEntityTeleportedOnServer", at = @At("TAIL"))
    private void shenronGatewayCrossed(Entity traveler, CallbackInfo ci) {
        if (UnknownGateway.immersiveTag(portalTag)) UnknownGateway.immersiveCrossed((Entity) (Object) this, traveler);
    }
}
