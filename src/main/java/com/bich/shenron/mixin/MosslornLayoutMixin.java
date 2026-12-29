package com.bich.shenron.mixin;

import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.shattered.ShatteredChunkGenerator;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldDimensions.class)
abstract class MosslornLayoutMixin {
    // WorldDimensions.bake prefers datapacks over level.dat. Preserve just the recorded
    // algorithm before that choice and before the server saves the merged registry.
    @Inject(method = "bake", at = @At("HEAD"))
    private void shenron$restoreLayout(Registry<LevelStem> registry, CallbackInfoReturnable<WorldDimensions.Complete> ci) {
        var key = ResourceKey.create(Registries.LEVEL_STEM, UnknownRealm.KEY.location());
        var saved = ((WorldDimensions) (Object) this).dimensions().get(key);
        var current = registry.get(key);
        if (saved != null && saved.generator() instanceof ShatteredChunkGenerator previous
                && current != null && current.generator() instanceof ShatteredChunkGenerator active) {
            active.restoreLayout(previous);
        }
    }
}
