package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Level.class)
abstract class ShenronBlockDestroyVfxMixin {
    @WrapOperation(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;levelEvent(ILnet/minecraft/core/BlockPos;I)V"))
    private void shenron$skipVanillaDebris(Level level, int event, BlockPos point, int state, Operation<Void> original,
                                          BlockPos ignoredPosition, boolean drops, Entity actor) {
        if (event != 2001 || !shenron$ownsPresentation(actor)) original.call(level, event, point, state);
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean shenron$ownsPresentation(Entity actor) {
        return actor instanceof ShenronBossEntity boss && (boss.isDeathCharging()
                || boss.isDeathCinematic() || boss.isDeathLanding() || boss.hasCinematicPose());
    }

}
