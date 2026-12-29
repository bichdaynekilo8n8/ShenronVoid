package com.bich.shenron.mixin;

import com.bich.shenron.world.altar.AltarReconstruction;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;

@Mixin(Explosion.class)
abstract class AltarExplosionMixin {
    @Unique private Set<BlockPos> shenron$rejected;

    @WrapOperation(method = "finalizeExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;onExplosionHit(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Explosion;Ljava/util/function/BiConsumer;)V"))
    private void shenron$explodeWithoutLoot(BlockState state, Level level, BlockPos pos, Explosion explosion,
                                            BiConsumer<ItemStack, BlockPos> drops, Operation<Void> original) {
        if (!(level instanceof ServerLevel server) || !AltarReconstruction.isAuthoredBlock(server, pos, state)) {
            original.call(state, level, pos, explosion, drops);
            return;
        }
        if (!level.destroyBlock(pos, false)) {
            if (shenron$rejected == null) shenron$rejected = new HashSet<>();
            shenron$rejected.add(pos);
        }
    }

    @Inject(method = "finalizeExplosion", at = @At("RETURN"))
    private void shenron$omitRejectedBlocksFromPacket(boolean particles, CallbackInfo callback) {
        if (shenron$rejected == null) return;
        ((Explosion) (Object) this).getToBlow().removeAll(shenron$rejected);
        shenron$rejected = null;
    }
}
