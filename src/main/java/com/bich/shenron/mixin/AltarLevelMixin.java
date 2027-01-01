package com.bich.shenron.mixin;

import com.bich.shenron.reborn.world.EternityArena;
import com.bich.shenron.world.altar.AltarReconstruction;
import com.bich.shenron.world.fracture.DomainBoundary;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Level.class)
abstract class AltarLevelMixin {
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="tickBlockEntities",
            at=@org.spongepowered.asm.mixin.injection.At(value="INVOKE",
                    target="Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"))
    private void shenron$domainTicker(net.minecraft.world.level.block.entity.TickingBlockEntity ticker,Operation<Void> original) {
        if(!((Object)this instanceof ServerLevel level) || !DomainBoundary.freezeTicker(level,ticker.getPos()))
            original.call(ticker);
    }

    @WrapMethod(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z")
    private boolean shenron$trackAltarDamage(BlockPos pos, BlockState state, int flags, int recursion, Operation<Boolean> original) {
        if ((Object) this instanceof ServerLevel level && (!EternityArena.allowWrite(level, pos, state) || !DomainBoundary.allowWrite(level, pos, state))) return false;
        if ((Object) this instanceof ServerLevel level && AltarReconstruction.inArena(level, pos)) {
            return AltarReconstruction.changeBlock(level, pos, state, () -> original.call(pos, state, flags, recursion));
        }
        return original.call(pos, state, flags, recursion);
    }

    @WrapMethod(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z")
    private boolean shenron$destroyAltarBlock(BlockPos pos, boolean drops, Entity source, int recursion, Operation<Boolean> original) {
        if ((Object) this instanceof ServerLevel level
                && (EternityArena.protectedAt(level, pos) || !DomainBoundary.breakable(level, pos) || !com.bich.shenron.world.altar.AltarEncounter.canBreak(source, level, pos))) return false;
        if ((Object) this instanceof ServerLevel level && AltarReconstruction.inArena(level, pos)) {
            var state = level.getBlockState(pos);
            if (AltarReconstruction.protectedFromBreak(level, pos, state)) return false;
            if (AltarReconstruction.isAuthoredBlock(level, pos, state)) drops = false;
        }
        return original.call(pos, drops, source, recursion);
    }
}
