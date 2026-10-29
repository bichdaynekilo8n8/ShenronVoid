package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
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
    @Inject(method = "getMaxHealth", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockMaximumHealth(CallbackInfoReturnable<Float> callback) {
        if ((Object) this instanceof ShenronBossEntity boss
                && boss.isMaximumHealthLockActive()) {
            callback.setReturnValue(boss.getLockedMaximumHealth());
        }
    }

    @Inject(method = "getAttributeValue", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockMaximumHealthAttributeValue(
            Holder<Attribute> attribute, CallbackInfoReturnable<Double> callback) {
        if (attribute.equals(Attributes.MAX_HEALTH)
                && (Object) this instanceof ShenronBossEntity boss
                && boss.isMaximumHealthLockActive()) {
            callback.setReturnValue((double) boss.getLockedMaximumHealth());
        }
    }

    @Inject(method = "getAttributeBaseValue", at = @At("HEAD"), cancellable = true)
    private void shenronvoid$lockMaximumHealthAttributeBaseValue(
            Holder<Attribute> attribute, CallbackInfoReturnable<Double> callback) {
        if (attribute.equals(Attributes.MAX_HEALTH)
                && (Object) this instanceof ShenronBossEntity boss
                && boss.isMaximumHealthLockActive()) {
            callback.setReturnValue((double) boss.getLockedMaximumHealth());
        }
    }
}
