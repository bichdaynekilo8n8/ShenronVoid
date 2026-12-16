package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Moi noi doc MAX_HEALTH cua Shenron deu nhan gia tri co dinh theo phase. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMaxHealthMixin {
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "actuallyHurt", at = @At(
            value = "INVOKE", target = "Lnet/neoforged/neoforge/common/damagesource/DamageContainer;getNewDamage()F",
            ordinal = 2))
    private float shenronvoid$capGuardianDamage(net.neoforged.neoforge.common.damagesource.DamageContainer container,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Float> original,
            net.minecraft.world.damagesource.DamageSource source, float amount) {
        float damage = original.call(container);
        float capped = com.bich.shenron.world.fracture.GuardiansOfReality.capDamage((LivingEntity)(Object)this, source, damage);
        if (capped < damage) container.setNewDamage(capped);
        return capped;
    }

    @Inject(method = "getMaxHealth", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockMaximumHealth(CallbackInfoReturnable<Float> callback) {
        if (com.bich.shenron.combat.ShenronWardenSummon.marked((LivingEntity)(Object)this)) {
            callback.setReturnValue(1000000F);
        } else if ((Object) this instanceof ShenronBossEntity boss
                && boss.isMaximumHealthLockActive()) {
            callback.setReturnValue(boss.getLockedMaximumHealth());
        } else if ((Object) this instanceof LindverEntity body && body.getBossMaximumHealth() > 0.0F) {
            callback.setReturnValue(body.getBossMaximumHealth());
        }
    }

    @Inject(method = "getAttributeValue", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockMaximumHealthAttributeValue(
            Holder<Attribute> attribute, CallbackInfoReturnable<Double> callback) {
        Double summoned = com.bich.shenron.combat.ShenronWardenSummon.attribute((LivingEntity)(Object)this, attribute);
        if (summoned != null) { callback.setReturnValue(summoned); return; }
        if (attribute.equals(Attributes.MAX_HEALTH)
                && (Object) this instanceof ShenronBossEntity boss
                && boss.isMaximumHealthLockActive()) {
            callback.setReturnValue((double) boss.getLockedMaximumHealth());
        } else if (attribute.equals(Attributes.MAX_HEALTH)
                && (Object) this instanceof LindverEntity body && body.getBossMaximumHealth() > 0.0F) {
            callback.setReturnValue((double) body.getBossMaximumHealth());
        }
    }

    @Inject(method = "getAttributeBaseValue", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockMaximumHealthAttributeBaseValue(
            Holder<Attribute> attribute, CallbackInfoReturnable<Double> callback) {
        Double summoned = com.bich.shenron.combat.ShenronWardenSummon.attribute((LivingEntity)(Object)this, attribute);
        if (summoned != null) { callback.setReturnValue(summoned); return; }
        if (attribute.equals(Attributes.MAX_HEALTH)
                && (Object) this instanceof ShenronBossEntity boss
                && boss.isMaximumHealthLockActive()) {
            callback.setReturnValue((double) boss.getLockedMaximumHealth());
        } else if (attribute.equals(Attributes.MAX_HEALTH)
                && (Object) this instanceof LindverEntity body && body.getBossMaximumHealth() > 0.0F) {
            callback.setReturnValue((double) body.getBossMaximumHealth());
        }
    }
}
