package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardiansOfReality;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.UUID;

@Mixin(EndDragonFight.class)
abstract class FractureDragonFightMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow private UUID dragonUUID;

    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerBossEvent;setVisible(Z)V"))
    private void shenron$guardianBar(ServerBossEvent bar, boolean visible) {
        bar.setVisible(GuardiansOfReality.dragonBar(level, dragonUUID, bar, visible));
    }
}
