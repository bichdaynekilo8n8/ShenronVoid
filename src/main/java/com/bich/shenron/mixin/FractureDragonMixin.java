package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.bich.shenron.world.fracture.GuardiansOfReality;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnderDragon.class)
abstract class FractureDragonMixin {
    @Inject(method = "hurt(Lnet/minecraft/world/entity/boss/EnderDragonPart;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At("HEAD"), cancellable = true)
    private void shenron$guardAwakening(EnderDragonPart part, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        if (GuardiansOfReality.awakening((EnderDragon) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "tickDeath", at = @At("HEAD"))
    private void shenron$beginFracture(CallbackInfo ci) {
        RealityFracture.duringDeath((EnderDragon) (Object) this);
    }

    @Inject(method = "tickDeath", at = @At("RETURN"))
    private void shenron$commitFracture(CallbackInfo ci) {
        var dragon = (EnderDragon) (Object) this;
        if (dragon.dragonDeathTime == FractureTimeline.SKY && dragon.isRemoved()) RealityFracture.afterDeath(dragon);
    }
}
