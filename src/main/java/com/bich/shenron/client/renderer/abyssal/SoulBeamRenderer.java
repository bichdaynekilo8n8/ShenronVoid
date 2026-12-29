package com.bich.shenron.client.renderer.abyssal;

import net.minecraft.world.entity.monster.warden.Warden;
import com.bich.shenron.client.renderer.BossCombatVfx;
import com.bich.shenron.client.renderer.SharedVfx;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.AbyssalTiming;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

public final class SoulBeamRenderer {
   public static void render(Warden boss, float partialTick, PoseStack poseStack, MultiBufferSource buffer) {
      var cast = GuardianAppearance.combat(boss);
      var feet = boss.getPosition(partialTick);
      if (cast.attack() == GuardianAttack.RESONANCE_CASCADE && cast.range() > 0) {
         BossCombatVfx.stream(poseStack, buffer, BossCombatVfx.eye(boss, partialTick), cast.from().subtract(feet),
               cast.to().subtract(feet), SharedVfx.Profile.ABYSSAL, cast.abyssalAge(boss.level().getGameTime() + (double) partialTick),
               .58, .86, cast.tick());
         return;
      }
      if (cast.attack() != GuardianAttack.SOUL_BEAM) return;
      Vec3 origin = AbyssalTiming.chest(feet);
      Vec3 heart = com.bich.shenron.client.renderer.GuardianAwakeningVfx.wardenHeart(boss, partialTick);
      if (cast.range() <= .8F) {
         double age = boss.level().getGameTime() + partialTick - cast.tick();
         if (cast.from().distanceToSqr(cast.to()) > 1 && age < AbyssalTiming.timeline(cast.abyssalState(),cast.phase()).release()) {
            BossCombatVfx.orb(poseStack, buffer, BossCombatVfx.eye(boss, partialTick), heart.subtract(feet),
                  SharedVfx.Profile.ABYSSAL, age, .25 + .19 * Math.min(1, age / 20), .64, cast.tick());
            poseStack.pushPose();
            try {
               poseStack.translate(0, origin.y - feet.y, 0);
               com.bich.shenron.client.renderer.GuardianAssets.link(poseStack, buffer, cast.to().subtract(origin),
                     age, .055F, .58, 0x7deef0);
            } finally { poseStack.popPose(); }
         }
         return;
      }
      Vec3 dir = cast.to().subtract(origin).normalize();
      float len = (float) origin.distanceTo(cast.to()) - .8F;
      if (len <= .01F) return;
      var start = origin.subtract(feet).add(dir.scale(.8));
      var end = cast.to().subtract(feet);
      var eye = BossCombatVfx.eye(boss, partialTick);
      double age = cast.abyssalAge(boss.level().getGameTime() + (double) partialTick);
      boolean reduced = com.bich.shenron.world.altar.CovenantClientConfig.REALITY_REDUCED_FLASH.get();
      BossCombatVfx.beam(poseStack, buffer, eye, start, end, SharedVfx.Profile.ABYSSAL,
            age * (1 + .12 * cast.phase()), cast.attack().beamRadius(), reduced ? .58 : .90, cast.tick());
      BossCombatVfx.trail(poseStack, buffer, eye, heart.subtract(feet), start, SharedVfx.Profile.ABYSSAL, .31, .61);
      BossCombatVfx.flash(poseStack, buffer, eye, end, SharedVfx.Profile.ABYSSAL,
            cast.attack().beamRadius() * 1.25, reduced ? .13 : .27);
   }
}
