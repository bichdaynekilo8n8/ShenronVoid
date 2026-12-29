package com.bich.shenron.mixin;

import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class AltarMovementMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 shenron$limitArenaMovement(Vec3 movement) {
        var entity = (Entity)(Object)this;
        return com.bich.shenron.world.fracture.DomainBoundary.motion(entity, AltarEncounter.limitMotion(entity, movement));
    }
}
