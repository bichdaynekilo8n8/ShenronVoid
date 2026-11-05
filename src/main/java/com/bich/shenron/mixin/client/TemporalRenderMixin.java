package com.bich.shenron.mixin.client;

import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(EntityRenderDispatcher.class)
public abstract class TemporalRenderMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private float shenron$interpolation(float partial, Entity entity, double x, double y, double z,
                                        float yaw, float originalPartial, PoseStack stack,
                                        MultiBufferSource buffers, int light) {
        if (!TemporalDominion.slowed(entity)) return partial;
        return (TemporalClock.advances(entity.level().getGameTime() - 1) ? 0 : .5F) + partial * .5F;
    }
}
