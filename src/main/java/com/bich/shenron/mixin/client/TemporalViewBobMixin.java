package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GameRenderer.class)
public abstract class TemporalViewBobMixin {
    @ModifyVariable(method={"bobView","bobHurt"},at=@At("HEAD"),ordinal=0,argsOnly=true)
    private float shenron$bob(float partial) {
        var player=Minecraft.getInstance().player;
        if(player==null||!TemporalDominion.slowed(player))return partial;
        return (TemporalClock.advances(player.level().getGameTime()-1)?0:.5F)+partial*.5F;
    }
}
