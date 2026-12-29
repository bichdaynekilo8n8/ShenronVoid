package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.GuardianModels;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class GuardianDispatcherMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private <E extends Entity> void shenron$guardianFormation(EntityRenderer<E> renderer, E entity, float yaw, float partial,
            PoseStack pose, MultiBufferSource buffers, int light, Operation<Void> original) {
        original.call(renderer, entity, yaw, partial, pose, buffers, light);
        if (entity instanceof LivingEntity boss && !(boss instanceof EnderDragon))
            GuardianModels.form(boss, yaw, partial, pose, buffers, light);
    }

    @Inject(method = "getRenderer", at = @At("RETURN"), cancellable = true)
    private void shenron$guardianModel(Entity entity, CallbackInfoReturnable<EntityRenderer<?>> cir) {
        var replacement = GuardianModels.replacement(entity);
        if (replacement != null) cir.setReturnValue(replacement);
    }

    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private void shenron$guardianWings(Entity entity, Frustum frustum, double x, double y, double z,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && entity instanceof EnderDragon dragon && GuardianModels.showDragon(dragon))
            cir.setReturnValue(GuardianModels.inFrustum(dragon, frustum, x, y, z, 18));
    }
}
