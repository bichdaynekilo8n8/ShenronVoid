package com.bich.shenron.mixin.client;

import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.RelicComponents;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The exact server-confirmed pickup is already voiced by CLAIM. Preserve item animation and XP. */
@Mixin(ClientPacketListener.class)
abstract class RelicPickupSoundMixin {
    @WrapWithCondition(method = "handleTakeItemEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V",
            ordinal = 1))
    private boolean shenron$pickup(ClientLevel level, double x, double y, double z, SoundEvent sound,
                                  SoundSource category, float volume, float pitch, boolean delay,
                                  @Local(argsOnly = true) ClientboundTakeItemEntityPacket packet) {
        if (!(level.getEntity(packet.getItemId()) instanceof ItemEntity drop)) return true;
        var stack = drop.getItem();
        return !RealityFracture.isRelic(stack) || !stack.has(RelicComponents.ID.get()) || !stack.has(RelicComponents.SEAL.get());
    }
}
