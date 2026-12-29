package com.bich.shenron.odm;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.DeltaTracker;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import org.joml.Matrix4f;

public final class ODMFlightFeel {
   private static final int MAX_LINES = 48;
   private static final int TORPEDO_EXTRA_LINES = 40;
   private static final float TORPEDO_ALPHA_BOOST = 0.8F;
   private static final double LINES_START_SPEED = 0.8;
   private static final double LINES_FULL_SPEED = 3.0;
   private static final float MAX_ALPHA = 0.35F;
   private static final float INTENSITY_LERP = 0.3F;
   private static final float TORPEDO_INNER_PULL = 0.15F;
   private static final float TORPEDO_IN = 0.5F;
   private static final float TORPEDO_OUT = 0.2F;
   private static float torpedoSurge;
   private static final double RUMBLE_START_SPEED = 0.5;
   private static final float RUMBLE_BASE = 0.012F;
   private static final float RUMBLE_AT_SPEED = 0.04F;
   private static final double RUMBLE_FULL_SPEED = 3.0;
   private static final RandomSource RANDOM = RandomSource.create();
   private static final Line[] LINES = createLines();
   private static float intensity, previousIntensity, previousTorpedoSurge;
   private static long odmUntil = -1L;
   private static boolean wasBoosting = false;

   private ODMFlightFeel() {
   }


   static void tick(Minecraft mc) {
      if (!mc.isPaused()) {
         LocalPlayer player = mc.player;
         float target = 0.0F;
         if (player != null) {
            boolean realistic = flyingOnOdm(player);
            if (realistic || ODMClient.isFlying()) {
               double speed = player.getDeltaMovement().length();
               target = (float) Math.clamp((speed - LINES_START_SPEED) / (LINES_FULL_SPEED - LINES_START_SPEED), 0, 1);
               if (realistic && speed > RUMBLE_START_SPEED) {
                  float share = (float) Math.min(1, (speed - RUMBLE_START_SPEED) / (RUMBLE_FULL_SPEED - RUMBLE_START_SPEED));
                  CameraShakeHandler.odmRumble(RUMBLE_BASE + RUMBLE_AT_SPEED * share);
               }
            }
            boostJolt(player);
         }

         previousIntensity = intensity;
         intensity = Mth.lerp(INTENSITY_LERP, intensity, target);
         if (intensity < 0.01F) {
            intensity = 0.0F;
         }

         boolean torpedoing = player != null && ODMAnimationHandler.isLocalTorpedoing();
         previousTorpedoSurge = torpedoSurge;
         torpedoSurge = Mth.lerp(torpedoing ? TORPEDO_IN : TORPEDO_OUT, torpedoSurge, torpedoing ? 1 : 0);
         if (torpedoSurge < 0.01F && !torpedoing) {
            torpedoSurge = 0.0F;
         }

      }
   }

   private static Line[] createLines() {
      var lines = new Line[MAX_LINES + TORPEDO_EXTRA_LINES];
      for (int i = 0; i < lines.length; i++) {
         lines[i] = new Line(RANDOM.nextFloat() * (float) (Math.PI * 2), 0.45F + RANDOM.nextFloat() * 0.4F,
               0.004F + RANDOM.nextFloat() * 0.01F, 0.4F + RANDOM.nextFloat() * 0.6F);
      }
      return lines;
   }

   private static void boostJolt(LocalPlayer player) {
      boolean active = RealisticODM.isEnabled()
         && !player.isSpectator()
         && !player.isPassenger()
         && OdmItems.isODMGear(OdmHarness.getGear(player).getItem());
      var hooks = RemoteHookTracker.getHookData(player.getId());
      boolean boosting = hooks != null && hooks.isBoosting;
      if (active && boosting != wasBoosting) CameraShakeHandler.odmRumble(boosting ? 0.7F : 0.4F);
      wasBoosting = boosting;
   }

   private static boolean flyingOnOdm(LocalPlayer player) {
      if (!RealisticODM.isEnabled()
         || player.isSpectator()
         || player.isPassenger()
         || player.onGround()
         || player.getAbilities().flying
         || player.isFallFlying()) {
         return false;
      }

      if (!OdmItems.isODMGear(OdmHarness.getGear(player).getItem())) {
         return false;
      }

      long now = player.level().getGameTime();
      HookPoint l = ODMTickHandler.getLeftHook();
      HookPoint r = ODMTickHandler.getRightHook();
      boolean hooked = l != null || r != null;
      if (hooked) {
         odmUntil = now + 30L;
      }

      return hooked || now <= odmUntil;
   }

   static void renderLines(GuiGraphics graphics, DeltaTracker delta) {
      float partial = delta.getGameTimeDeltaPartialTick(false);
      float surge = Mth.lerp(partial, previousTorpedoSurge, torpedoSurge);
      float strength = Math.max(Mth.lerp(partial, previousIntensity, intensity), surge);
      float visibleLines = MAX_LINES * strength + TORPEDO_EXTRA_LINES * surge;
      if (visibleLines > 0.1F) {
         Minecraft mc = Minecraft.getInstance();
         float width = mc.getWindow().getGuiScaledWidth();
         float height = mc.getWindow().getGuiScaledHeight();
         float centreX = width * 0.5F;
         float centreY = height * 0.5F;
         float reach = (float)Math.sqrt(centreX * centreX + centreY * centreY) * 1.1F;
         Matrix4f pose = graphics.pose().last().pose();
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         RenderSystem.disableDepthTest();
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();
         RenderSystem.setShader(GameRenderer::getPositionColorShader);
         BufferBuilder builder = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

         float opacity = MAX_ALPHA * strength * (1 + TORPEDO_ALPHA_BOOST * surge);
         for (int i = 0; i < Math.min(LINES.length, Mth.ceil(visibleLines)); i++) {
            Line line = LINES[i];
            float inner = line.inner() - TORPEDO_INNER_PULL * surge;
            float alpha = opacity * line.alpha() * Math.min(1, visibleLines - i);
            float tipX = centreX + Mth.cos(line.angle()) * inner * reach;
            float tipY = centreY + Mth.sin(line.angle()) * inner * reach;
            float leftAngle = line.angle() - line.halfWidth();
            float rightAngle = line.angle() + line.halfWidth();
            builder.addVertex(pose, tipX, tipY, 0.0F).setColor(1.0F, 1.0F, 1.0F, 0.0F);
            builder.addVertex(pose, centreX + Mth.cos(rightAngle) * reach, centreY + Mth.sin(rightAngle) * reach, 0.0F)
               .setColor(1.0F, 1.0F, 1.0F, alpha);
            builder.addVertex(pose, centreX + Mth.cos(leftAngle) * reach, centreY + Mth.sin(leftAngle) * reach, 0.0F)
               .setColor(1.0F, 1.0F, 1.0F, alpha);
         }

         MeshData mesh = builder.build();
         if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
         }

         RenderSystem.disableBlend();
         RenderSystem.enableDepthTest();
      }
   }

   static void reset() {
      intensity = previousIntensity = torpedoSurge = previousTorpedoSurge = 0;
      odmUntil = -1;
      wasBoosting = false;
   }

   private record Line(float angle, float inner, float halfWidth, float alpha) {
   }
}
