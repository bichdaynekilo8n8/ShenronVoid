package com.bich.shenron.mixin;

import com.bich.shenron.world.NoOxygenEnvironment;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FoodData.class)
public abstract class NoOxygenFoodRegenerationMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean shenron$foodRegeneration(GameRules rules, GameRules.Key<GameRules.BooleanValue> rule,
                                             Operation<Boolean> original, Player player) {
        return original.call(rules, rule)
                && (rule != GameRules.RULE_NATURAL_REGENERATION || !NoOxygenEnvironment.blocksNaturalRegeneration(player));
    }
}
