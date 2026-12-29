package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.RelicChannel;
import com.bich.shenron.world.fracture.WitherPhaseProfile;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import com.bich.shenron.world.fracture.ReincarnatedSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WitherBoss.class)
abstract class ReincarnatedWitherMixin extends net.minecraft.world.entity.monster.Monster {
    protected ReincarnatedWitherMixin(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.monster.Monster> type,
                                     net.minecraft.world.level.Level level) { super(type, level); }

    // Mob.serverAiStep is already suppressed. WitherBoss.aiStep also steers and dampens Y before it.
    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void shenron$flight(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (!level().isClientSide && (shenron$reincarnated() || RelicChannel.bound(this))) {
            super.aiStep();
            ci.cancel();
        }
    }

    @Inject(method = "performRangedAttack(IDDDZ)V", at = @At("HEAD"), cancellable = true)
    private void shenron$sealSkulls(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (RelicChannel.bound(this)) ci.cancel();
    }

    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "performRangedAttack(IDDDZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean shenron$hudShot(boolean added, int head, double x, double y, double z, boolean blue) {
        // Vanilla alternates its two side muzzles with indices 2 and 3.
        if (added) GuardianAppearance.witherShot(this, head == 0 ? 0 : 1 + ((head-1) & 1), blue);
        return added;
    }

    @Override public void travel(net.minecraft.world.phys.Vec3 input) {
        if (!level().isClientSide && shenron$reincarnated() && isAlive() && !isNoAi()) {
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            resetFallDistance();
        } else super.travel(input);
    }

    @Unique private boolean shenron$reincarnated() {
        return GuardianAppearance.started((WitherBoss)(Object)this) >= 0;
    }

    @Inject(method = "isPowered", at = @At("HEAD"), cancellable = true)
    private void shenron$armor(CallbackInfoReturnable<Boolean> cir) {
        if (!shenron$reincarnated()) return;
        WitherBoss boss = (WitherBoss)(Object)this;
        float ratio = boss.getHealth() / boss.getMaxHealth();
        cir.setReturnValue(WitherPhaseProfile.powered(ratio, GuardianAppearance.armor(boss)));
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void shenron$deflect(DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        WitherBoss boss = (WitherBoss)(Object)this;
        if (shenron$reincarnated() && source.getDirectEntity() instanceof Projectile projectile && boss.isPowered()
                && !com.bich.shenron.world.fracture.GuardiansOfReality.reflectedSkull(projectile, boss)) {
            boss.playSound(ReincarnatedSounds.boss("deflect_skull"), 2.5F, ReincarnatedSounds.pitch());
            cir.setReturnValue(false);
        }
    }

    @Override protected float getSoundVolume() {
        return shenron$reincarnated() ? 10f : super.getSoundVolume();
    }

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void shenron$ambient(CallbackInfoReturnable<SoundEvent> cir) {
        if (shenron$reincarnated()) cir.setReturnValue(ReincarnatedSounds.boss(
                ((WitherBoss)(Object)this).isPowered() ? "idle_weak" : "idle"));
    }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void shenron$death(CallbackInfoReturnable<SoundEvent> cir) {
        // Both the vanilla hurt path and entity event 3 would otherwise play the cry early.
        if (shenron$reincarnated()) cir.setReturnValue(null);
    }

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void shenron$hurt(CallbackInfoReturnable<SoundEvent> cir) {
        if (shenron$reincarnated()) cir.setReturnValue(ReincarnatedSounds.boss("hurt"));
    }
}
