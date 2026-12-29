package com.bich.shenron.mixin;

import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.VerticalSpaceLoop;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class VerticalLoopConnectionMixin implements VerticalSpaceLoop.Connection {
    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow private int awaitingTeleport;
    @Shadow private Entity lastVehicle;
    @Shadow private double vehicleFirstGoodY;
    @Shadow private double vehicleLastGoodY;
    @Shadow public abstract void resetPosition();
    @Unique private int shenron$wrapTeleport = -1;

    @WrapMethod(method = "handleMovePlayer")
    private void shenron$afterAcceptedPlayerMove(ServerboundMovePlayerPacket packet, Operation<Void> original) {
        if (!player.serverLevel().getServer().isSameThread() || !player.level().dimension().equals(UnknownRealm.KEY)) {
            original.call(packet);
            return;
        }
        double before = player.getY();
        original.call(packet);
        if (awaitingPositionFromClient == null && before != player.getY()) VerticalSpaceLoop.afterMovement(player, before);
    }

    @WrapMethod(method = "handleMoveVehicle")
    private void shenron$afterAcceptedVehicleMove(ServerboundMoveVehiclePacket packet, Operation<Void> original) {
        if (!player.serverLevel().getServer().isSameThread() || !player.level().dimension().equals(UnknownRealm.KEY)) {
            original.call(packet);
            return;
        }
        var root = player.getRootVehicle();
        double before = root.getY();
        original.call(packet);
        if (awaitingPositionFromClient == null && root.getControllingPassenger() == player && before != root.getY()) {
            VerticalSpaceLoop.afterMovement(root, before);
        }
    }

    @Override
    public boolean waitingForTeleport() {
        return awaitingPositionFromClient != null;
    }

    @Override
    public void sendVerticalWrap(double y, Entity root) {
        player.connection.teleport(player.getX(), y, player.getZ(), player.getYRot(), player.getXRot(), RelativeMovement.ALL);
        shenron$wrapTeleport = awaitingTeleport;
        resetPosition();
        if (root != player && root.getControllingPassenger() == player) {
            if (lastVehicle == root) {
                vehicleFirstGoodY = root.getY();
                vehicleLastGoodY = root.getY();
            }
            player.connection.send(new ClientboundMoveVehiclePacket(root));
        }
    }

    @Inject(method = "updateAwaitingTeleport", at = @At("HEAD"), cancellable = true)
    private void shenron$awaitRelativeWrap(CallbackInfoReturnable<Boolean> callback) {
        // The original correction is delivered by the ordered connection. Do not replay
        // its relative offset or let vanilla send an absolute correction that clears motion.
        if (awaitingPositionFromClient != null && awaitingTeleport == shenron$wrapTeleport) callback.setReturnValue(true);
    }
}
