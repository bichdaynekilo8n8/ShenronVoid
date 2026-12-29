package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardiansOfReality;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WitherSkull.class)
abstract class GuardianWitherSkullMixin extends AbstractHurtingProjectile {
    protected GuardianWitherSkullMixin(EntityType<? extends AbstractHurtingProjectile> type, Level level) {
        super(type, level);
    }

    @Inject(method = "getInertia", at = @At("HEAD"), cancellable = true)
    private void shenron$skullSpeed(CallbackInfoReturnable<Float> cir) {
        if (GuardianAppearance.marked(this) && ((WitherSkull)(Object)this).isDangerous()) cir.setReturnValue(.89F);
    }

    @Override
    public boolean isPickable() {
        return GuardianAppearance.reflectable(this) || super.isPickable();
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void shenron$reflectGuardianSkull(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (source.getDirectEntity() instanceof ServerPlayer player
                && GuardiansOfReality.reflectGuardianSkull((WitherSkull)(Object)this, player)) cir.setReturnValue(true);
    }
}
