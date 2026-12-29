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

import com.bich.shenron.reborn.entity.SkyBeam;

public final class SkyBeamRenderer extends EntityRenderer<SkyBeam> {
   public SkyBeamRenderer(Context context) {
      super(context);
      shadowRadius = 0;
   }

   @Override
   public ResourceLocation getTextureLocation(SkyBeam entity) {
      return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/vfx/shared/motion.png");
   }

   @Override
   public void render(SkyBeam beam, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
      if (ShaderPackState.shadowPass() || beam.isInvisible()) return;
      var eye = BossCombatVfx.eye(beam, partial);
      var ground = new Vec3(0, .05, 0);
      var sky = new Vec3(0, 60, 0);
      double age = beam.tickCount + partial;
      int warning = beam.warningTicks();
      double radius = beam.radius();
      if (age < warning) {
         double progress = age / warning;
         pose.pushPose();
         try {
            pose.translate(0, .05, 0);
            com.bich.shenron.client.renderer.ShenronVfxGeometry.ring(
                  buffers.getBuffer(com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER),
                  pose, radius, .055, 64, 0, 0xbadca2ff);
         } finally { pose.popPose(); }
         BossCombatVfx.flash(pose, buffers, eye, ground, SharedVfx.Profile.ETERNITY, .23 + progress * .38, .63);
         BossCombatVfx.beam(pose, buffers, eye, ground, sky, SharedVfx.Profile.ETERNITY, age,
               .035 + progress * .095, .45, beam.getId());
      } else {
         double progress = Math.clamp((age - warning) / 10, 0, 1);
         double fade = 1 - progress;
         BossCombatVfx.beam(pose, buffers, eye, ground, sky, SharedVfx.Profile.ETERNITY, age,
               .21 + fade * 1.24, fade, beam.getId());
         BossCombatVfx.pressure(pose, buffers, eye, ground, SharedVfx.Profile.ETERNITY, age,
               progress, radius, fade * .82, beam.getId());
         BossCombatVfx.flash(pose, buffers, eye, ground, SharedVfx.Profile.ETERNITY, radius * .61, fade * fade);
      }
   }

   @Override
   public boolean shouldRender(SkyBeam entity, Frustum frustum, double x, double y, double z) {
      return entity.shouldRender(x, y, z);
   }
}
