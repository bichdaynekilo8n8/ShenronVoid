package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.RelicChannel;
import com.bich.shenron.world.fracture.WitherLegion;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
abstract class GuardianMobAiMixin {
    @Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
    private void shenron$legionDaylight(CallbackInfoReturnable<Boolean> cir) {
        if (WitherLegion.tagged((Mob)(Object)this)) cir.setReturnValue(false);
    }

    @Inject(method = "playAmbientSound", at = @At("HEAD"), cancellable = true)
    private void shenron$possessedAmbient(CallbackInfo ci) {
        Mob mob = (Mob)(Object)this;
        if (!GuardianAppearance.servantSkin(mob)) return;
        ci.cancel();
        mob.playSound(
                com.bich.shenron.world.fracture.ReincarnatedSounds.get("entity.possessed.idle"), 1, com.bich.shenron.world.fracture.ReincarnatedSounds.pitch());
    }

    @Inject(method = "playHurtSound", at = @At("HEAD"), cancellable = true)
    private void shenron$possessedHurt(CallbackInfo ci) {
        Mob mob = (Mob)(Object)this;
        if (!GuardianAppearance.servantSkin(mob)) return;
        ci.cancel();
        mob.playSound(
                com.bich.shenron.world.fracture.ReincarnatedSounds.get("entity.possessed.hurt"), 1, com.bich.shenron.world.fracture.ReincarnatedSounds.pitch());
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void shenron$guardianGoals(CallbackInfo ci) {
        Mob mob = (Mob)(Object)this;
        if (RelicChannel.bound(mob) || mob instanceof WitherBoss boss && GuardianAppearance.started(boss) >= 0) ci.cancel();
    }
}
