package com.bich.shenron.mixin.reborn;

import com.bich.shenron.reborn.monster.DragonEffects;
import com.bich.shenron.reborn.world.IslandChains;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EndDragonFight.class)
public abstract class EnderDragonFightMixin {
   @Shadow @org.spongepowered.asm.mixin.Final private ServerLevel level;

   @Inject(method = "onCrystalDestroyed", at = @At("HEAD"))
   private void betterenderdragon$snapChain(EndCrystal crystal, DamageSource source, CallbackInfo ci) {
      if (!com.bich.shenron.reborn.BetterEnderDragon.active(level)) return;
      com.bich.shenron.reborn.monster.DragonEvents.crystal(level, crystal, source);
      IslandChains.onCrystalDestroyed(this.level, crystal);
      DragonEffects.screenFx(this.level, crystal.position(), (byte)2);
   }
}
