package com.bich.shenron.mixin;

import com.bich.shenron.command.ForceSkillTest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chunk saves must never persist a temporary force-test phase or dummy target. */
@Mixin(Entity.class)
public abstract class CommandTestSaveMixin {
    @Inject(method = "saveWithoutId", at = @At("RETURN"))
    private void shenronvoid$savePreTestState(CompoundTag tag, CallbackInfoReturnable<CompoundTag> callback) {
        ForceSkillTest.writeSavedState((Entity)(Object)this, callback.getReturnValue());
    }
}
