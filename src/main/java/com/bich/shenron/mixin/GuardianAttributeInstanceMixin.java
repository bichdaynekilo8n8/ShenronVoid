package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianCombatConfig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AttributeInstance.class)
abstract class GuardianAttributeInstanceMixin {
    @WrapOperation(method = "calculateValue", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/attributes/Attribute;sanitizeValue(D)D"))
    private double shenron$guardianHealth(Attribute attribute, double value, Operation<Double> original) {
        if (attribute == Attributes.MAX_HEALTH.value() && GuardianCombatConfig.balanced((AttributeInstance)(Object)this)
                && Double.isFinite(value)) return Math.clamp(value, 1, 1_000_000);
        return original.call(attribute, value);
    }
}
