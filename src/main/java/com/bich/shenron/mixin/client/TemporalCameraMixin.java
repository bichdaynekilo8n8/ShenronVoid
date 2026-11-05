package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Camera.class)
public abstract class TemporalCameraMixin {
    @Shadow private Entity entity;
    @Redirect(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(DDD)D"))
    private double shenron$camera(double partial, double from, double to) {
        if (entity != null && TemporalDominion.slowed(entity))
            partial = (TemporalClock.advances(entity.level().getGameTime() - 1) ? 0 : .5) + partial * .5;
        return Mth.lerp(partial, from, to);
    }
}
