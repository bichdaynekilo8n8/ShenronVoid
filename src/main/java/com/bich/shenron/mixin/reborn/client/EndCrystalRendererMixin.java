package com.bich.shenron.mixin.reborn.client;

import com.bich.shenron.reborn.client.CrystalChains;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EndCrystalRenderer.class)
abstract class EndCrystalRendererMixin {
    @Inject(method = "shouldRender(Lnet/minecraft/world/entity/boss/enderdragon/EndCrystal;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",
            at = @At("HEAD"), cancellable = true)
    private void shenron$chainVisibility(EndCrystal crystal, net.minecraft.client.renderer.culling.Frustum frustum,
                                       double x, double y, double z, CallbackInfoReturnable<Boolean> result) {
        if (!CrystalChains.chained(crystal)) return;
        var anchor = com.bich.shenron.reborn.world.IslandChains.anchor(crystal);
        if (anchor == null) return;
        var start = com.bich.shenron.reborn.world.IslandChains.landing(anchor);
        var end = crystal.position().add(0, 1, 0);
        var line = end.subtract(start);
        double along = Math.clamp(new net.minecraft.world.phys.Vec3(x, y, z).subtract(start).dot(line)
                / Math.max(1, line.lengthSqr()), 0, 1);
        var close = start.add(line.scale(along));
        if (close.distanceToSqr(x, y, z) < 88 * 88
                && frustum.isVisible(new net.minecraft.world.phys.AABB(start, end).inflate(1.5, 16, 1.5)))
            result.setReturnValue(true);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/boss/enderdragon/EndCrystal;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("TAIL"))
    private void reborn$chain(EndCrystal crystal, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        CrystalChains.submit(crystal, partial, pose, buffers);
    }
}
