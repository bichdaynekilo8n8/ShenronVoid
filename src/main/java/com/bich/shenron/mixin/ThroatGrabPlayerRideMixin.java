package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class ThroatGrabPlayerRideMixin {
    @WrapOperation(method = "rideTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;wantsToStopRiding()Z"))
    private boolean shenron$keepChokehold(Player player, Operation<Boolean> original) {
        return !(player.getVehicle() instanceof ShenronBossEntity boss && boss.throatGrabAge(0) >= 0)
                && original.call(player);
    }
}
