package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A held player's autosave must never store Shenron as their personal vehicle. */
@Mixin(ServerPlayer.class)
public abstract class ThroatGrabPassengerSaveMixin {
    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void shenron$dropTemporaryVehicle(CompoundTag tag, CallbackInfo callback) {
        if (((ServerPlayer) (Object) this).getVehicle() instanceof ShenronBossEntity) tag.remove("RootVehicle");
    }
}
