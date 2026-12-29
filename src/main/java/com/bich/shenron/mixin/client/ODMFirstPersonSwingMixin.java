package com.bich.shenron.mixin.client;

import com.bich.shenron.odm.ODMClient;
import com.bich.shenron.odm.BladeItem;
import com.bich.shenron.odm.ODMPlayerAnimations;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandRenderer.class)
abstract class ODMFirstPersonSwingMixin {
    @WrapOperation(method = "renderHandsWithItems", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void shenron$odmAnimateBothHands(ItemInHandRenderer renderer, AbstractClientPlayer player, float partialTick,
                                            float pitch, InteractionHand hand, float vanillaSwing, ItemStack stack,
                                            float equip, PoseStack poses, MultiBufferSource buffers, int light,
                                            Operation<Void> original) {
        if (!(player instanceof LocalPlayer local) || !(stack.getItem() instanceof BladeItem)) {
            original.call(renderer, player, partialTick, pitch, hand, vanillaSwing, stack, equip, poses, buffers, light);
            return;
        }
        float progress = ODMClient.bladeSwingProgress(local, hand, partialTick, vanillaSwing);
        poses.pushPose();
        try {
            ODMPlayerAnimations.firstPersonPose(local, hand, partialTick, poses);
            original.call(renderer, player, partialTick, pitch, hand, progress, stack, equip, poses, buffers, light);
        } finally {
            poses.popPose();
        }
    }
}
