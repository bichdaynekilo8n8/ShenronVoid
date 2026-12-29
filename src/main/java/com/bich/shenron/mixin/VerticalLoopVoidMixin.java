package com.bich.shenron.mixin;

import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.VerticalSpaceLoop;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class VerticalLoopVoidMixin {
    @Inject(method = "checkBelowWorld", at = @At("HEAD"), cancellable = true)
    private void shenron$avoidVoidBetweenWraps(CallbackInfo callback) {
        var entity = (Entity) (Object) this;
        if (entity.getY() < VerticalSpaceLoop.BOTTOM && entity.level().dimension().equals(UnknownRealm.KEY)
                && VerticalSpaceLoop.supported(entity.getRootVehicle())) {
            callback.cancel();
        }
    }
}
