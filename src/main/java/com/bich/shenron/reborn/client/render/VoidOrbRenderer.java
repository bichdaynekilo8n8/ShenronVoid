package com.bich.shenron.reborn.client.render;

import com.bich.shenron.client.renderer.BossCombatVfx;
import com.bich.shenron.client.renderer.SharedVfx;
import com.bich.shenron.client.renderer.ShaderPackState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import com.bich.shenron.reborn.entity.VoidOrb;

public final class VoidOrbRenderer extends EntityRenderer<VoidOrb> {
   public VoidOrbRenderer(Context context) {
      super(context);
      shadowRadius = 0;
   }

   @Override
   public ResourceLocation getTextureLocation(VoidOrb entity) {
      return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/vfx/shared/motion.png");
   }

   @Override
   public void render(VoidOrb orb, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
      if (ShaderPackState.shadowPass() || orb.isInvisible()) return;
      var eye = BossCombatVfx.eye(orb, partial);
      var world = orb.getPosition(partial);
      var center = new Vec3(0, orb.getBbHeight() * .5, 0);
      double age = orb.tickCount + partial;
      double charge = Math.clamp(orb.charge(), 0, 1);
      double fire = Math.clamp((orb.beam() - partial) / 6.0, 0, 1);
      double size = .66 + charge * .37;
      BossCombatVfx.projectileTrail(pose, buffers, orb, partial, eye, center, SharedVfx.Profile.ETERNITY, .32);
      for (int i = 0; i < orb.targetCount(); i++) {
         var target = orb.beamEnd(i);
         var end = new Vec3(target.x(), target.y(), target.z()).subtract(world);
         if (fire > 0) {
            BossCombatVfx.beam(pose, buffers, eye, center, end, SharedVfx.Profile.ETERNITY, age,
                  .13 + fire * .23, fire, orb.getId() + i);
         } else if (charge > 0) {
            BossCombatVfx.stream(pose, buffers, eye, center, end, SharedVfx.Profile.ETERNITY, age,
                  .30, .23 + charge * .46, orb.getId() + i);
         }
      }
      BossCombatVfx.orb(pose, buffers, eye, center, SharedVfx.Profile.ETERNITY, age, size, .9, orb.getId());
   }

   @Override
   public boolean shouldRender(VoidOrb entity, Frustum frustum, double x, double y, double z) {
      return entity.shouldRender(x, y, z);
   }
}
