package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class ShenronLandingVfxMixin {
    @WrapOperation(method = "checkFallDamage", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/block/state/BlockState;addLandingEffects(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/LivingEntity;I)Z"))
    private boolean shenron$landingVfx(BlockState block, ServerLevel level, BlockPos floor, BlockState state,
                                       LivingEntity entity, int amount, Operation<Boolean> original) {
        if (entity instanceof ShenronBossEntity boss && boss.isDeathLanding()) return true;
        return original.call(block, level, floor, state, entity, amount);
    }
}
