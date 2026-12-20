package com.bich.shenron.mixin;

import com.bich.shenron.temporal.TemporalDomain;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freeze gameplay packets on the SERVER thread; connection ticks, keepalives and UI keep running. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class TemporalDomainPacketsMixin {
    @Shadow public ServerPlayer player;
    @Shadow public abstract void ackBlockChangesUpTo(int sequence);
    @Shadow private boolean clientIsFloating;
    @Shadow private int aboveGroundTickCount;
    @Shadow private boolean clientVehicleIsFloating;
    @Shadow private int aboveGroundVehicleTickCount;
    @Inject(method="tick",at=@At("HEAD"))
    private void shenron$noFalseFlyingKick(CallbackInfo ci){
        if(TemporalDomain.affected(player)&&TemporalDominion.rate(player)<1){
            clientIsFloating=false;clientVehicleIsFloating=false;
            aboveGroundTickCount=0;aboveGroundVehicleTickCount=0;
        }
    }

    @Unique private long shenron$lastCorrection=Long.MIN_VALUE;
    @Unique private boolean shenron$stopped(){
        return TemporalDomain.affected(player)&&TemporalDominion.rate(player)<=0
                || com.bich.shenron.world.fracture.DomainBoundary.stunned(player);
    }
    @Unique private static final String THREAD="Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";
    @Inject(method="handleMovePlayer",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void shenron$move(ServerboundMovePlayerPacket packet,CallbackInfo ci){
        if(!shenron$stopped())return;
        if(com.bich.shenron.world.fracture.DomainBoundary.stunned(player)){
            float yaw=packet.getYRot(player.getYRot()), pitch=packet.getXRot(player.getXRot());
            if(Float.isFinite(yaw)&&Float.isFinite(pitch)) {
                player.setYRot(yaw);
                player.setXRot(Math.clamp(pitch,-90f,90f));
            }
            ci.cancel();
            return;
        }
        long now=player.level().getGameTime();
        if(shenron$lastCorrection==Long.MIN_VALUE||now-shenron$lastCorrection>=10){
            shenron$lastCorrection=now;
            player.connection.teleport(player.getX(),player.getY(),player.getZ(),player.getYRot(),player.getXRot());
        }
        ci.cancel();
    }
    @Inject(method="handleMoveVehicle",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void shenron$vehicle(ServerboundMoveVehiclePacket packet,CallbackInfo ci){if(shenron$stopped())ci.cancel();}
    @Inject(method="handleInteract",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void shenron$attack(ServerboundInteractPacket packet,CallbackInfo ci){if(shenron$stopped())ci.cancel();}
    @Inject(method="handlePlayerAction",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void shenron$action(ServerboundPlayerActionPacket packet,CallbackInfo ci){
        if(shenron$stopped()){if(packet.getSequence()>=0)ackBlockChangesUpTo(packet.getSequence());ci.cancel();}
    }
    @Inject(method="handleUseItem",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void shenron$use(ServerboundUseItemPacket packet,CallbackInfo ci){
        if(shenron$stopped()){ackBlockChangesUpTo(packet.getSequence());ci.cancel();}
    }
    @Inject(method="handleUseItemOn",at=@At(value="INVOKE",target=THREAD,shift=At.Shift.AFTER),cancellable=true)
    private void shenron$useOn(ServerboundUseItemOnPacket packet,CallbackInfo ci){
        if(shenron$stopped()){ackBlockChangesUpTo(packet.getSequence());ci.cancel();}
    }
}
