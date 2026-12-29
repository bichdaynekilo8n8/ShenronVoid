package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class TemporalHandsMixin {
    @WrapMethod(method = "renderHandsWithItems")
    private void shenron$handView(float partial, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                  LocalPlayer player, int light, Operation<Void> original) {
        CinematicRenderPipeline.beginHand();
        try {
            original.call(partial, pose, buffers, player, light);
        } finally {
            CinematicRenderPipeline.endHand();
        }
    }

    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void shenron$handsTick(CallbackInfo ci) {
        var player=Minecraft.getInstance().player;
        if(player!=null&&TemporalDominion.skip(player))ci.cancel();
    }
    @ModifyVariable(method="renderHandsWithItems",at=@At("HEAD"),ordinal=0,argsOnly=true)
    private float shenron$handsFrame(float partial) {
        var player=Minecraft.getInstance().player;
        if(player==null||!TemporalDominion.slowed(player))return partial;
        return TemporalDominion.partial(player,partial);
    }
}
