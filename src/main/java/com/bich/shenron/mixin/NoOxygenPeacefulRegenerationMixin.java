package com.bich.shenron.mixin;

import com.bich.shenron.world.NoOxygenEnvironment;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class NoOxygenPeacefulRegenerationMixin {
    @WrapWithCondition(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;heal(F)V"))
    private boolean shenron$peacefulHealing(Player player, float amount) {
        return !NoOxygenEnvironment.blocksNaturalRegeneration(player);
    }
}
