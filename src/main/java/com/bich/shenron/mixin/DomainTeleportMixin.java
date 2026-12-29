package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.DomainBoundary;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Set;

@Mixin(ServerPlayer.class)
abstract class DomainTeleportMixin {
    @Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true)
    private void shenron$insideVault(double x, double y, double z, CallbackInfo ci) {
        var player = (ServerPlayer)(Object)this;
        if (!DomainBoundary.canLand(player, player.serverLevel(), x, y, z)) ci.cancel();
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
            at = @At("HEAD"), cancellable = true)
    private void shenron$allowTransfer(ServerLevel level, double x, double y, double z,
                                            Set<RelativeMovement> relative, float yaw, float pitch,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (!DomainBoundary.canLand((ServerPlayer)(Object)this, level, x, y, z)) cir.setReturnValue(false);
    }
}
