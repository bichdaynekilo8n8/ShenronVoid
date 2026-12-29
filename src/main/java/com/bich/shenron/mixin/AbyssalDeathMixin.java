package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class AbyssalDeathMixin {
    @Inject(method = "tickDeath", at = @At("HEAD"), cancellable = true)
    private void shenron$abyssalDeath(CallbackInfo ci) {
        if ((Object)this instanceof net.minecraft.world.entity.boss.wither.WitherBoss wither
                && GuardianAppearance.started(wither) >= 0 && wither.deathTime < 199) {
            wither.deathTime++;
            if (wither.deathTime == 90 && !wither.level().isClientSide)
                wither.playSound(com.bich.shenron.world.fracture.ReincarnatedSounds.boss("death"), 50f, 1f);
            wither.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            // Let vanilla finish removal at 200. The usual death event already handled drops and progression.
            ci.cancel();
            return;
        }
        if ((Object)this instanceof Warden warden && GuardianAppearance.started(warden) >= 0 && warden.deathTime < 99) {
            warden.deathTime++;
            com.bich.shenron.world.fracture.AbyssalCombat.deathFrame(warden);
            ci.cancel();
        }
    }
}
