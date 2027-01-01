package com.bich.shenron.mixin.reborn;

import com.bich.shenron.reborn.monster.DragonSkills;
import com.bich.shenron.reborn.monster.BEDAttachments;
import com.bich.shenron.reborn.monster.ServerData;
import com.bich.shenron.reborn.monster.ai.FlightPose;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.boss.EnderDragonPart;
import org.spongepowered.asm.mixin.Unique;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.DragonPhaseInstance;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EnderDragon.class)
public abstract class EnderDragonMixin implements FlightPose.Client {
   @Shadow @Nullable public net.minecraft.world.entity.boss.enderdragon.EndCrystal nearestCrystal;
   @org.spongepowered.asm.mixin.Unique
   private static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> REBORN_IMMUNE =
      net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
         net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid", "reborn_dragon_immune"));

   @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "checkWalls", at = @At(
      value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"))
   private boolean reborn$protectAltar(net.minecraft.world.level.block.state.BlockState state,
      net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> tag,
      com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original) {
      return original.call(state, tag) || tag == net.minecraft.tags.BlockTags.DRAGON_IMMUNE
            && state.is(REBORN_IMMUNE) && com.bich.shenron.reborn.BetterEnderDragon.visible((EnderDragon)(Object)this);
   }

   @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
   private void betterenderdragon$beforeAiStep(CallbackInfo ci) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      if (GuardianAppearance.impactAnchor(dragon) != null) return;
      if (dragon.level() instanceof ServerLevel level && (dragon.hasData(com.bich.shenron.reborn.monster.BEDAttachments.SERVER) || com.bich.shenron.reborn.BetterEnderDragon.active(dragon))) {
         DragonSkills.tick(dragon, level);
      }
   }

   @Unique private FlightPose reborn$pose;
   @Unique private FlightPose reborn$clientPose;
   @Override public FlightPose reborn$flight() { return reborn$clientPose; }

   @Inject(method = "checkCrystals", at = @At("HEAD"))
   private void shenron$dropUnmanagedCrystal(CallbackInfo ci) {
      var dragon = (EnderDragon)(Object)this;
      if (nearestCrystal != null && dragon.level() instanceof ServerLevel server
            && com.bich.shenron.reborn.BetterEnderDragon.active(dragon)
            && !com.bich.shenron.reborn.world.EternityArena.get(server).isOwned(nearestCrystal))
         nearestCrystal = null;
   }

   @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "checkCrystals", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
   private <T extends Entity> List<T> shenron$healingCrystals(net.minecraft.world.level.Level level, Class<T> type,
         net.minecraft.world.phys.AABB area, com.llamalad7.mixinextras.injector.wrapoperation.Operation<List<T>> original) {
      var found = original.call(level, type, area);
      var dragon = (EnderDragon)(Object)this;
      if (!(level instanceof ServerLevel server) || !com.bich.shenron.reborn.BetterEnderDragon.active(dragon)) return found;
      var arena = com.bich.shenron.reborn.world.EternityArena.get(server);
      return found.stream().filter(e -> e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal c && arena.isOwned(c)).toList();
   }

   // Keep vanilla's part history, contacts and tracking. Only replace the offsets that
   // would otherwise be reconstructed from the vanilla phase's delayed flight history.
   @Inject(method = "tickPart", at = @At("HEAD"), cancellable = true)
   private void reborn$position(EnderDragonPart part, double x, double y, double z, CallbackInfo ci) {
      EnderDragon d = (EnderDragon)(Object)this;
      if (!Boolean.TRUE.equals(d.getExistingDataOrNull(BEDAttachments.FLYING))) {
         reborn$clientPose=null;
         return;
      }
      if (reborn$pose == null) {
         if(d.level().isClientSide) reborn$pose=reborn$clientPose=FlightPose.receive(d,reborn$clientPose);
         else reborn$pose=ServerData.intelligence(d).flight.pose(d);
      }
      var parts = d.getSubEntities();
      for (int i=0; i<parts.length; i++) if (part == parts[i]) {
         part.setPos(reborn$pose.point(d,i));
         ci.cancel();
         return;
      }
   }

   @Inject(method = "checkWalls", at = @At("HEAD"), cancellable = true)
   private void reborn$preserveTerrain(net.minecraft.world.phys.AABB box,
         org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> result) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      if (GuardianAppearance.impactAnchor(dragon) != null) result.setReturnValue(false);
      else if (DragonSkills.pausesPhase(dragon))
         result.setReturnValue(ServerData.intelligence(dragon).flight.touchesWall(dragon,box));
   }

   @Inject(method = "tickDeath", at = @At("HEAD"))
   private void reborn$releaseOnDeath(CallbackInfo ci) {
      DragonSkills.cleanup((EnderDragon)(Object)this);
   }

   @ModifyArg(method = "aiStep", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;knockBack(Lnet/minecraft/server/level/ServerLevel;Ljava/util/List;)V"), index = 1)
   private List<Entity> reborn$wingContact(List<Entity> targets) {
      return reborn$filterContact(targets);
   }

   // Prevent vanilla contact and an animation keyframe from damaging a player together.
   @ModifyArg(method = "aiStep", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;hurt(Ljava/util/List;)V"), index = 0)
   private List<Entity> reborn$headContact(List<Entity> targets) {
      return reborn$filterContact(targets);
   }

   @org.spongepowered.asm.mixin.Unique
   private List<Entity> reborn$filterContact(List<Entity> targets) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      if (GuardianAppearance.impactAnchor(dragon) != null) return List.of();
      if (targets.isEmpty() || !DragonSkills.pausesPhase(dragon)) return targets;
      return targets.stream().filter(e -> !(e instanceof ServerPlayer p) || !DragonSkills.replacesContact(dragon, p)).toList();
   }

   @ModifyArg(method = {"hurt(Ljava/util/List;)V", "knockBack"}, at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 1)
   private float shenron$contactDamage(float vanillaDamage) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      return com.bich.shenron.reborn.BetterEnderDragon.active(dragon)
            ? (float)dragon.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
                  * (vanillaDamage / 10.0F) : vanillaDamage;
   }

   @Inject(method = "aiStep", at = @At("TAIL"))
   private void reborn$afterMovement(CallbackInfo ci) {
      reborn$pose = null;
      EnderDragon dragon = (EnderDragon)(Object)this;
      if (dragon.level() instanceof ServerLevel level) DragonSkills.finishChargeBite(dragon, level);
   }

   @Inject(method = "onFlap", at = @At("HEAD"), cancellable = true)
   private void betterenderdragon$noPerchedFlap(CallbackInfo ci) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      if (com.bich.shenron.reborn.BetterEnderDragon.visible(dragon) && dragon.getPhaseManager().getCurrentPhase().isSitting()) {
         ci.cancel();
      }
   }

   @Redirect(
      method = "aiStep",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/boss/enderdragon/phases/DragonPhaseInstance;doServerTick()V"
      )
   )
   private void betterenderdragon$phaseTick(DragonPhaseInstance phase) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      if (GuardianAppearance.impactAnchor(dragon) == null && !DragonSkills.pausesPhase(dragon)) {
         phase.doServerTick();
      }
   }

   // Vanilla still advances flapTime, history and all eight parts outside the phase callbacks.
   @WrapWithCondition(method = "aiStep", at = @At(value = "INVOKE",
         target = "Lnet/minecraft/world/entity/boss/enderdragon/phases/DragonPhaseInstance;doClientTick()V"))
   private boolean reborn$allowPhaseEffects(DragonPhaseInstance phase) {
      return GuardianAppearance.impactAnchor((EnderDragon)(Object)this) == null;
   }

   @Redirect(
      method = "aiStep",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/boss/enderdragon/phases/DragonPhaseInstance;getFlyTargetLocation()Lnet/minecraft/world/phys/Vec3;"
      )
   )
   private @Nullable Vec3 betterenderdragon$flyTarget(DragonPhaseInstance phase) {
      EnderDragon dragon = (EnderDragon)(Object)this;
      return GuardianAppearance.impactAnchor(dragon) != null || DragonSkills.pausesPhase(dragon) ? null : phase.getFlyTargetLocation();
   }
}
