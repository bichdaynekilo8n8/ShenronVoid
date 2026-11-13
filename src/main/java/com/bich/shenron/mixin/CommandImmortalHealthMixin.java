package com.bich.shenron.mixin;

import com.bich.shenron.command.CommandImmortality;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.damagesource.DamageSource;

/** Preserve the final HP write, so lethal hurt still executes its nonlethal reactions. */
@Mixin(LivingEntity.class)
public abstract class CommandImmortalHealthMixin {
    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$preventCommandDeath(DamageSource source, CallbackInfo callback) {
        if (CommandImmortality.blocksHealthLoss((LivingEntity)(Object)this)) callback.cancel();
    }

    @ModifyVariable(method = "setHealth(F)V", at = @At("HEAD"), argsOnly = true)
    private float shenronvoid$preserveCommandHealth(float requested) {
        return CommandImmortality.preserveHealth((LivingEntity)(Object)this, requested);
    }
}
