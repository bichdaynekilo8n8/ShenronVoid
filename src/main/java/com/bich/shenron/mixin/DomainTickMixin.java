package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.DomainBoundary;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class DomainTickMixin {
    @Inject(method="tickBlock",at=@At("HEAD"),cancellable=true)
    private void shenron$deferBlock(BlockPos pos,Block block,CallbackInfo ci) {
        var level=(ServerLevel)(Object)this;
        if(DomainBoundary.paused(level,pos)) { level.scheduleTick(pos,block,1); ci.cancel(); }
    }
    @Inject(method="tickFluid",at=@At("HEAD"),cancellable=true)
    private void shenron$deferFluid(BlockPos pos,Fluid fluid,CallbackInfo ci) {
        var level=(ServerLevel)(Object)this;
        if(DomainBoundary.paused(level,pos)) { level.scheduleTick(pos,fluid,1); ci.cancel(); }
    }
}
