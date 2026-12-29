package com.bich.shenron.mixin;

import com.bich.shenron.combat.ShenronAbsoluteCommand;
import com.bich.shenron.odm.ODMFlight;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ODMServerMovementMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow private boolean clientIsFloating;
    @Shadow private int aboveGroundTickCount;
    @Shadow public abstract void resetPosition();

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
            shift = At.Shift.AFTER), cancellable = true)
    private void shenron$odmLookOnly(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (awaitingPositionFromClient != null || !ODMFlight.controlling(player)) return;
        if (!Double.isFinite(packet.getX(player.getX())) || !Double.isFinite(packet.getY(player.getY()))
                || !Double.isFinite(packet.getZ(player.getZ())) || !Float.isFinite(packet.getYRot(player.getYRot()))
                || !Float.isFinite(packet.getXRot(player.getXRot()))) return;
        float yaw = packet.getYRot(player.getYRot());
        float pitch = packet.getXRot(player.getXRot());
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            player.setYRot(Mth.wrapDegrees(yaw));
            player.setXRot(Mth.clamp(pitch, -90, 90));
            player.resetLastActionTime();
        }
        clientIsFloating = false;
        aboveGroundTickCount = 0;
        resetPosition();
        ci.cancel();
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;setKnownMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void shenron$recordOdmHandover(ServerPlayer player, Vec3 movement, Operation<Void> original) {
        original.call(player, movement);
        ShenronAbsoluteCommand.acceptedMotion(player, movement);
        ODMFlight.acceptedVanillaMove(player);
    }

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"))
    private void shenron$odmTeleport(double x, double y, double z, float yaw, float pitch, java.util.Set<?> flags, CallbackInfo ci) {
        ShenronAbsoluteCommand.forcedMotion(player, 12);
        if (ODMFlight.clear(player)) {
            clientIsFloating = false;
            aboveGroundTickCount = 0;
        }
    }
}
