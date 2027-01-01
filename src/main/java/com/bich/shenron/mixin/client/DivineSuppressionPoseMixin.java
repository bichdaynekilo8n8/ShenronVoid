package com.bich.shenron.mixin.client;

import com.bich.shenron.client.event.HeavenlyPunishmentEffects;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class DivineSuppressionPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void shenron$collapse(LivingEntity entity, float limbSwing, float limbAmount, float age,
                                  float yaw, float pitch, CallbackInfo ci) {
        HeavenlyPunishmentEffects.pose((HumanoidModel<?>) (Object) this, entity, age);
    }
}
