package com.bich.shenron.mixin.reborn;

import com.bich.shenron.reborn.world.EternityArena;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class EternityChunkMixin {
    @Shadow public abstract Level getLevel();

    @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
    private void shenron$protectEternity(BlockPos pos, BlockState state, boolean moving,
                                        CallbackInfoReturnable<BlockState> callback) {
        if (getLevel() instanceof ServerLevel level && !EternityArena.allowWrite(level, pos, state)) {
            callback.setReturnValue(null);
        }
    }
}
