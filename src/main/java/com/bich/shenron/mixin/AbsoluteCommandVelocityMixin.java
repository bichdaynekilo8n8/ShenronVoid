package com.bich.shenron.mixin;

import com.bich.shenron.combat.ShenronAbsoluteCommand;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntity.class)
abstract class AbsoluteCommandVelocityMixin {
    @Shadow @Final private Entity entity;

    @Inject(method = "sendChanges", at = @At("HEAD"))
    private void shenron$serverVelocity(CallbackInfo ci) {
        if (entity instanceof ServerPlayer player && player.hurtMarked)
            ShenronAbsoluteCommand.forcedMotion(player, 12);
    }
}
