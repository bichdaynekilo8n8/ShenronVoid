package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.ODMFlightFeel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(Camera.class)
abstract class ODMFlightCameraMixin {
    @Shadow private Entity entity;
    @Shadow private float partialTickTime;

    @ModifyArgs(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"))
    private void shenron$odmVisualCorrection(Args args) {
        if (entity == null || entity != Minecraft.getInstance().player) return;
        var offset = ODMFlightFeel.cameraOffset(partialTickTime);
        args.set(0, args.<Double>get(0) + offset.x);
        args.set(1, args.<Double>get(1) + offset.y);
        args.set(2, args.<Double>get(2) + offset.z);
    }
}
