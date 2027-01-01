package com.bich.shenron.mixin;

import com.bich.shenron.odm.ODMFlight;
import com.bich.shenron.odm.ODMNetworking;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
abstract class ODMTravelMixin {
    @ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true)
    private Vec3 shenron$odmTravelInput(Vec3 input) {
        if ((Object) this instanceof ServerPlayer player && ODMFlight.controlling(player)) {
            Vec3 intent = ODMFlight.travelInput(player, input);
            ODMFlight.checkTravelPath(player, intent);
            return intent;
        }
        if ((Object) this instanceof Player player && ODMNetworking.controlsLocalTravel(player)) {
            ODMFlight.checkTravelPath(player, input);
        }
        return input;
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isControlledByLocalInstance()Z"))
    private boolean shenron$odmAuthoritativeTravel(LivingEntity entity, Operation<Boolean> original) {
        return entity instanceof ServerPlayer player && ODMFlight.controlling(player) || original.call(entity);
    }
}
