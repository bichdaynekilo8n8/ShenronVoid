package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reject forced movement before Entity fires section/tracking lifecycle callbacks. */
@Mixin(Entity.class)
public abstract class EntityCombatLockMixin {
    @Inject(method = "setPosRaw(DDD)V", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockFinalRagePosition(double x, double y, double z, CallbackInfo callback) {
        if ((Object) this instanceof ShenronBossEntity boss && boss.blocksFinalRagePosition(x, y, z)) {
            callback.cancel();
        }
    }
}
