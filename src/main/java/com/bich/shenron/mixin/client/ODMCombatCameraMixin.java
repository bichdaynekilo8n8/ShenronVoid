package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.ODMCombatMode;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class ODMCombatCameraMixin {
    @Shadow protected abstract void move(float distance, float up, float side);

    @Inject(method = "setup", at = @At("TAIL"))
    private void shenron$odmShoulder(BlockGetter level, Entity entity, boolean detached, boolean reverse,
                                     float partialTick, CallbackInfo ci) {
        if (detached && !reverse && ODMCombatMode.panning(entity)) move(0, 0, 2);
    }
}
