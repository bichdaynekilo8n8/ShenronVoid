package com.bich.shenron.mixin;

import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Level.class)
public abstract class TemporalBlockEntitiesMixin {
    @Redirect(method = "tickBlockEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"))
    private void shenron$blockClock(TickingBlockEntity ticker) {
        if (!TemporalDominion.frozen((Level) (Object) this, ticker.getPos())) ticker.tick();
    }
}
