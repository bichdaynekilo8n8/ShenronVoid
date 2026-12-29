package com.bich.shenron.mixin;

import com.bich.shenron.world.altar.AltarReconstruction;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayerGameMode.class)
abstract class AltarPlayerBreakMixin {
    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;playerWillDestroy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState shenron$skipContainerDropBeforeRemoval(Block block, Level level, BlockPos pos, BlockState state,
                                                             Player player, Operation<BlockState> original) {
        if (state.hasBlockEntity() && level instanceof ServerLevel server && AltarReconstruction.isAuthoredBlock(server, pos, state)) {
            level.levelEvent(player, 2001, pos, Block.getId(state));
            return state;
        }
        return original.call(block, level, pos, state, player);
    }
}
