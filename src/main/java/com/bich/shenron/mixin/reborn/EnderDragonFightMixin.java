package com.bich.shenron.mixin.reborn;

import com.bich.shenron.reborn.monster.DragonEffects;
import com.bich.shenron.reborn.world.IslandChains;
import com.bich.shenron.reborn.world.EternityArena;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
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
   @Shadow private int crystalsAlive;

   @WrapMethod(method = "setDragonKilled")
   private void shenron$finishEternity(EnderDragon dragon, Operation<Void> original) {
      EternityArena.finishDragonFight(level, dragon.getUUID(), () -> original.call(dragon));
   }

   @Inject(method = "getCrystalsAlive", at = @At("HEAD"), cancellable = true)
   private void shenron$activeCrystals(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
      var arena = EternityArena.get(level);
      if (arena.committed() && com.bich.shenron.reborn.BetterEnderDragon.active(level)) cir.setReturnValue(arena.alive());
   }

   @Inject(method = "updateCrystalCount", at = @At("HEAD"), cancellable = true)
   private void shenron$eternityCrystalCount(CallbackInfo ci) {
      var arena = EternityArena.get(level);
      if (!arena.committed() || !com.bich.shenron.reborn.BetterEnderDragon.active(level)) return;
      crystalsAlive = arena.alive();
      ci.cancel();
   }

   @Inject(method = "onCrystalDestroyed", at = @At("HEAD"), cancellable = true)
   private void betterenderdragon$snapChain(EndCrystal crystal, DamageSource source, CallbackInfo ci) {
      var arena = EternityArena.get(level);
      if (!com.bich.shenron.reborn.BetterEnderDragon.active(level)) {
         if (arena.isOwned(crystal)) {
            arena.destroyed(level, crystal);
            ci.cancel();
         }
         return;
      }
      if (!arena.isOwned(crystal)) { ci.cancel(); return; }
      arena.destroyed(level, crystal);
      com.bich.shenron.reborn.monster.DragonEvents.crystal(level, crystal, source);
      IslandChains.onCrystalDestroyed(this.level, crystal);
      DragonEffects.screenFx(this.level, crystal.position(), (byte)2);
   }
}
