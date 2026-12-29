package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.RelicChannel;
import com.bich.shenron.world.fracture.abyssal.WRSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Warden.class)
abstract class AbyssalWardenMixin {
    @Unique private boolean shenron$abyssal() {
        return GuardianAppearance.started((Warden)(Object)this) >= 0;
    }

    @Inject(method = "clientDiggingParticles", at = @At("HEAD"), cancellable = true)
    private void shenron$awakenedDigging(net.minecraft.world.entity.AnimationState animation, CallbackInfo ci) {
        if (shenron$abyssal()) ci.cancel();
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
    private void shenron$awakenedDeathEffect(byte event, CallbackInfo ci) {
        if (event == 60 && shenron$abyssal()) ci.cancel();
    }

    @Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
    private void shenron$guardianBrain(CallbackInfo ci) {
        if (shenron$abyssal()) ci.cancel();
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void shenron$guardianMelee(CallbackInfoReturnable<Boolean> cir) {
        if (shenron$abyssal() || RelicChannel.bound((Warden)(Object)this)) cir.setReturnValue(false);
    }

    @Inject(method = "getSoundVolume", at = @At("HEAD"), cancellable = true)
    private void shenron$volume(CallbackInfoReturnable<Float> cir) {
        if (shenron$abyssal()) cir.setReturnValue(3f);
    }

    // Keep the vanilla heart animation, but the encounter already broadcasts a synchronized beat.
    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"), index = 5)
    private float shenron$heartbeat(float volume) {
        return shenron$abyssal() ? 0f : volume;
    }

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void shenron$ambient(CallbackInfoReturnable<SoundEvent> cir) {
        if (shenron$abyssal()) cir.setReturnValue(WRSounds.BOSS_AMBIENT.get());
    }

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void shenron$hurt(CallbackInfoReturnable<SoundEvent> cir) {
        if (shenron$abyssal()) cir.setReturnValue(WRSounds.BOSS_HURT.get());
    }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void shenron$death(CallbackInfoReturnable<SoundEvent> cir) {
        if (shenron$abyssal()) cir.setReturnValue(WRSounds.BOSS_DEATH.get());
    }

    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void shenron$step(CallbackInfo ci) {
        if (shenron$abyssal()) {
            ((Warden)(Object)this).playSound(WRSounds.BOSS_STEP.get(), 1.4F, 1);
            ci.cancel();
        }
    }
}
