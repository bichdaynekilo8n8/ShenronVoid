package com.bich.shenron.mixin.reborn;

import com.bich.shenron.reborn.monster.DragonSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonStrafePlayerPhase;
import net.minecraft.world.entity.projectile.DragonFireball;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(DragonStrafePlayerPhase.class)
public abstract class DragonStrafePlayerPhaseMixin extends net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonPhaseInstance {
   protected DragonStrafePlayerPhaseMixin(EnderDragon dragon) { super(dragon); }

   @Shadow
   private @Nullable LivingEntity attackTarget;

   @Redirect(
      method = "doServerTick",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z")
   )
   private boolean betterenderdragon$holdFireball(net.minecraft.world.level.Level level, Entity entity) {
      if (entity instanceof DragonFireball fireball
         && fireball.getOwner() instanceof EnderDragon dragon
         && DragonSkills.holdFireball(dragon, this.attackTarget)) {
         fireball.discard();
         return true;
      } else {
         return level.addFreshEntity(entity);
      }
   }

   @Redirect(
      method = "doServerTick",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/Level;levelEvent(Lnet/minecraft/world/entity/player/Player;ILnet/minecraft/core/BlockPos;I)V"
      )
   )
   private void betterenderdragon$shootSound(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player source, int type, BlockPos pos, int data) {
      if (!com.bich.shenron.reborn.BetterEnderDragon.active(this.dragon) || this.attackTarget == null || !DragonSkills.firesOnAnimation()) {
         level.levelEvent(source, type, pos, data);
      }
   }
}
