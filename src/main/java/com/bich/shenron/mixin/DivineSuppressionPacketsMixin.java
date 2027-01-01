package com.bich.shenron.mixin;

import com.bich.shenron.combat.DivineSuppression;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class DivineSuppressionPacketsMixin {
    @Shadow public ServerPlayer player;

    @Unique private static final String THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getX(D)D"))
    private double shenron$suppressX(ServerboundMovePlayerPacket packet, double current, Operation<Double> original) {
        double requested = original.call(packet, current);
        return DivineSuppression.hard(player) && Double.isFinite(requested) ? current : requested;
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getY(D)D"))
    private double shenron$suppressJump(ServerboundMovePlayerPacket packet, double current, Operation<Double> original) {
        double requested = original.call(packet, current);
        if (DivineSuppression.hard(player) && player.onGround() && !player.isInWaterOrBubble()
                && player.getDeltaMovement().y < .14 && Double.isFinite(requested) && requested > current)
            return current;
        return requested;
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getZ(D)D"))
    private double shenron$suppressZ(ServerboundMovePlayerPacket packet, double current, Operation<Double> original) {
        double requested = original.call(packet, current);
        return DivineSuppression.hard(player) && Double.isFinite(requested) ? current : requested;
    }

    @Inject(method = "handlePlayerAbilities", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER),
            cancellable = true)
    private void shenron$suppressFlight(ServerboundPlayerAbilitiesPacket packet, CallbackInfo ci) {
        if (packet.isFlying() && DivineSuppression.grounds(player)) ci.cancel();
    }

    @Inject(method = "handlePlayerCommand", at = @At(value = "INVOKE", target = THREAD, shift = At.Shift.AFTER),
            cancellable = true)
    private void shenron$suppressCommand(ServerboundPlayerCommandPacket packet, CallbackInfo ci) {
        var action = packet.getAction();
        if (action == ServerboundPlayerCommandPacket.Action.START_FALL_FLYING && DivineSuppression.grounds(player)
                || action == ServerboundPlayerCommandPacket.Action.START_SPRINTING && DivineSuppression.hard(player)) ci.cancel();
    }
}
