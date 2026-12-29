package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.GuardianModels;
import com.bich.shenron.client.renderer.GuardianMorphMaterials;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.WardenModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.WardenEmissiveLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WardenEmissiveLayer.class)
abstract class GuardianWardenGlowMorphMixin {
    private static final String RENDER = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/monster/warden/Warden;FFFFFF)V";

    @Inject(method = RENDER, at = @At("HEAD"), cancellable = true)
    private void shenron$finished(PoseStack pose, MultiBufferSource buffers, int light, Warden boss, float swing,
            float amount, float partial, float animation, float yaw, float pitch, CallbackInfo ci) {
        if (GuardianModels.dissolving(boss, partial) && GuardianAwakening.SCULK.original(GuardianModels.age(boss, partial)) <= 0)
            ci.cancel();
    }

    @ModifyArg(method = RENDER, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/RenderType;entityTranslucentEmissive(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;"))
    private ResourceLocation shenron$mask(ResourceLocation texture, @Local(argsOnly = true) Warden boss,
            @Local(argsOnly = true, ordinal = 2) float partial) {
        return GuardianModels.dissolving(boss, partial)
                ? GuardianMorphMaterials.outgoing(texture, GuardianAwakening.SCULK, GuardianModels.age(boss, partial)) : texture;
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/model/WardenModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void shenron$poseGlow(WardenModel<?> model, PoseStack pose, VertexConsumer buffer, int light, int overlay,
            int color, Operation<Void> draw, @Local(argsOnly = true) Warden boss, @Local(argsOnly = true, ordinal = 2) float partial) {
        if (GuardianModels.dissolving(boss, partial))
            GuardianModels.poseVanillaWarden(model, GuardianModels.age(boss, partial),
                    () -> draw.call(model, pose, buffer, light, overlay, color));
        else draw.call(model, pose, buffer, light, overlay, color);
    }
}
