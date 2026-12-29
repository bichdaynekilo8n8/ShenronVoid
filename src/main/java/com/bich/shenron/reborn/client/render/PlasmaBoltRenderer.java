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

import com.bich.shenron.reborn.entity.PlasmaBolt;

public final class PlasmaBoltRenderer extends EntityRenderer<PlasmaBolt> {
   public PlasmaBoltRenderer(Context context) {
      super(context);
      shadowRadius = 0;
   }

   @Override
   public ResourceLocation getTextureLocation(PlasmaBolt entity) {
      return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/vfx/shared/motion.png");
   }

   @Override
   public void render(PlasmaBolt bolt, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
      if (ShaderPackState.shadowPass() || bolt.isInvisible()) return;
      var eye = BossCombatVfx.eye(bolt, partial);
      var center = new Vec3(0, bolt.getBbHeight() * .5, 0);
      double age = bolt.tickCount + partial;
      double size = bolt.scale() * (.52 + .045 * Math.sin(age * .74));
      BossCombatVfx.projectileTrail(pose, buffers, bolt, partial, eye, center, SharedVfx.Profile.ETERNITY, size * .58);
      BossCombatVfx.orb(pose, buffers, eye, center, SharedVfx.Profile.ETERNITY, age, size, .95, bolt.getId());
   }

   @Override
   public boolean shouldRender(PlasmaBolt entity, Frustum frustum, double x, double y, double z) {
      return entity.shouldRender(x, y, z);
   }
}
