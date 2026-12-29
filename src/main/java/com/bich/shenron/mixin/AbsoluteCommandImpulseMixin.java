package com.bich.shenron.mixin;

import com.bich.shenron.combat.ShenronAbsoluteCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class AbsoluteCommandImpulseMixin {
    @Inject(method = "push(DDD)V", at = @At("HEAD"))
    private void shenron$impulse(double x, double y, double z, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && x * x + y * y + z * z > .0001)
            ShenronAbsoluteCommand.forcedMotion(player, 12);
    }

    @Inject(method = "move", at = @At("HEAD"))
    private void shenron$externalMove(MoverType type, Vec3 movement, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && type != MoverType.SELF && type != MoverType.PLAYER
                && movement.lengthSqr() > .0001) ShenronAbsoluteCommand.forcedMotion(player, 12);
    }
}
