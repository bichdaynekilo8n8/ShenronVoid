package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.GatewayEnvironment;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class GatewaySkyMixin {
    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getTimeOfDay(F)F"))
    private float shenronvoid$gatewayClock(float time) {
        return GatewayEnvironment.skyAngle(time);
    }

    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getStarBrightness(F)F"))
    private float shenronvoid$gatewayStars(float stars) {
        return GatewayEnvironment.stars(stars);
    }

    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getSkyColor(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 shenronvoid$gatewaySky(Vec3 color) {
        return GatewayEnvironment.skyColor(color);
    }

    @ModifyExpressionValue(method = "renderClouds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getCloudColor(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 shenronvoid$gatewayClouds(Vec3 color) {
        return GatewayEnvironment.cloudColor(color);
    }
}
