package com.bich.shenron.mixin;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.temporal.TemporalTickQueues;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.ticks.LevelTicks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import java.util.function.BiConsumer;

@Mixin(ServerLevel.class)
public abstract class TemporalWorldTicksMixin {
    @org.spongepowered.asm.mixin.Unique private static boolean shenron$blockEventLogged;
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
    private java.util.List<net.minecraft.world.level.BlockEventData> blockEventsToReschedule;
    @org.spongepowered.asm.mixin.Shadow
    private boolean doBlockEvent(net.minecraft.world.level.BlockEventData event) { throw new AssertionError(); }

    @Redirect(method = "runBlockEvents", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;doBlockEvent(Lnet/minecraft/world/level/BlockEventData;)Z"))
    private boolean shenron$blockEvent(ServerLevel level, net.minecraft.world.level.BlockEventData event) {
        if (TemporalDominion.frozen(level, event.pos())) {
            if (!shenron$blockEventLogged) {
                shenron$blockEventLogged = true;
                ShenronMod.LOGGER.debug("[P0/Mixin] ServerLevel deferred block event hook active");
            }
            // Reuse vanilla's reschedule queue; never drop piston/note-block work or spin in the queue.
            blockEventsToReschedule.add(event);
            return false;
        }
        return doBlockEvent(event);
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "tickPrecipitation", at = @At("HEAD"), cancellable = true)
    private void shenron$precipitation(BlockPos pos,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (TemporalDominion.frozen((ServerLevel) (Object) this, pos)) ci.cancel();
    }
    @Redirect(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/ticks/LevelTicks;tick(JILjava/util/function/BiConsumer;)V"))
    private <T> void shenron$scheduled(LevelTicks<T> scheduler, long time, int limit,
                                       BiConsumer<BlockPos, T> action) {
        ((TemporalTickQueues) scheduler).shenron$delay((ServerLevel) (Object) this);
        scheduler.tick(time, limit, action);
    }
    @Redirect(method = "tickChunk", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void shenron$randomBlock(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!TemporalDominion.frozen(level, pos)) state.randomTick(level, pos, random);
    }
    @Redirect(method = "tickChunk", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void shenron$randomFluid(FluidState state, net.minecraft.world.level.Level level,
                                    BlockPos pos, RandomSource random) {
        if (!TemporalDominion.frozen(level, pos)) state.randomTick(level, pos, random);
    }
}
