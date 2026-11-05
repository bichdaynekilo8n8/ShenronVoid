package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class TemporalHandsMixin {
    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void shenron$handsTick(CallbackInfo ci) {
        var player=Minecraft.getInstance().player;
        if(player!=null&&TemporalDominion.skip(player))ci.cancel();
    }
    @ModifyVariable(method="renderHandsWithItems",at=@At("HEAD"),ordinal=0,argsOnly=true)
    private float shenron$handsFrame(float partial) {
        var player=Minecraft.getInstance().player;
        if(player==null||!TemporalDominion.slowed(player))return partial;
        return (TemporalClock.advances(player.level().getGameTime()-1)?0:.5F)+partial*.5F;
    }
}
