package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;
import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.world.entity.monster.warden.Warden;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderGuiEvent.Post;
import net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.neoforged.neoforge.client.event.ViewportEvent.RenderFog;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class ClientFightEffects {
   private static float shakeStrength;
   private static int shakeTime;
   private static int shakeKick;
   private static Warden nearbyBoss;
   private static net.minecraft.client.multiplayer.ClientLevel lastLevel;
   private static float dazeLevel;
   private static float dazePrev;
   private static final ResourceLocation DAZE = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/misc/sculk_daze.png");

   private static float daze(float partialTick) {
      return Mth.lerp(partialTick, dazePrev, dazeLevel);
   }

   public static void addScreenShake(float strength, int durationTicks) {
      if (shakeTime <= 0 || strength >= shakeStrength) {
         shakeKick = 3;
      }

      shakeStrength = Math.clamp(Math.max(shakeStrength,strength),0,1);
      shakeTime = Math.clamp(Math.max(shakeTime,durationTicks),0,26);
   }

   @SubscribeEvent
   public static void onClientTick(ClientTickEvent.Post event) {
      Minecraft mc = Minecraft.getInstance();
      if (lastLevel != mc.level) {
         lastLevel = mc.level;
         nearbyBoss = null;
         shakeKick = shakeTime = 0;
         shakeStrength = dazeLevel = dazePrev = 0;
      }
      if (mc.level != null && mc.player != null) {
         if (!mc.isPaused()) {
            if (shakeKick > 0) {
               shakeKick--;
            }

            if (shakeTime > 0 && --shakeTime == 0) {
               shakeStrength = 0.0F;
            }

            if (mc.player.tickCount % 10 == 0 || nearbyBoss != null && nearbyBoss.level() != mc.level) {
               scanForBoss(mc);
            }

            MobEffectInstance daze = mc.player.getEffect(WREffects.SCULK_DAZE);
            float target = daze == null ? 0.0F : Math.min(1.0F, daze.getDuration() / 30.0F);
            dazePrev = dazeLevel;
            dazeLevel = dazeLevel + Mth.clamp(target - dazeLevel, -0.05F, 0.07F);
         }
      } else {
         nearbyBoss = null;
         dazeLevel = dazePrev = 0;
         shakeTime = 0;
         shakeStrength = 0.0F;
      }
   }

   private static void scanForBoss(Minecraft mc) {
      nearbyBoss = com.bich.shenron.reborn.client.BossMusic.nearbyWarden(mc);
   }

   @SubscribeEvent
   public static void onComputeCameraAngles(ComputeCameraAngles event) {
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
      if (com.bich.shenron.client.renderer.CinematicRenderPipeline.mainView()
            && shakeTime > 0 && CovenantClientConfig.REALITY_SHAKE.get() && !CovenantClientConfig.REDUCED.get()) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.player != null) {
            float time = mc.player.tickCount + (float)event.getPartialTick();
            float envelope = Math.min(1.0F, shakeTime / 8.0F);
            float intensity = 3.0F * shakeStrength * envelope * CovenantClientConfig.ABYSSAL_SHAKE.get().floatValue();
            float kick = shakeKick > 0 ? shakeKick * shakeStrength * .95F * CovenantClientConfig.ABYSSAL_SHAKE.get().floatValue() : 0.0F;
            if (CovenantClientConfig.REALITY_REDUCED_FLASH.get()) {
               intensity *= .38F;
               kick *= .25F;
            }
            event.setPitch(event.getPitch() + Mth.sin(time * 3.1F) * intensity + kick);
            event.setYaw(event.getYaw() + Mth.cos(time * 2.6F) * intensity);
            event.setRoll(event.getRoll() + Mth.sin(time * 3.7F) * intensity * 0.6F);
         }
      }
   }

   @SubscribeEvent
   public static void onRenderFog(RenderFog event) {
      if (!com.bich.shenron.client.renderer.CinematicRenderPipeline.mainView()) return;
      float d = daze((float)event.getPartialTick());
      boolean boss = nearbyBoss != null && CovenantClientConfig.REALITY_EFFECTS.get();
      if (boss || !(d < 0.01F)) {
         event.scaleFarPlaneDistance((boss ? 0.6F : 1.0F) * (1.0F - 0.45F * d));
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onRenderGui(Post event) {
      float d = daze(event.getPartialTick().getGameTimeDeltaPartialTick(false));
      if (!(d < 0.01F)) {
         GuiGraphics g = event.getGuiGraphics();
         int w = g.guiWidth();
         int h = g.guiHeight();
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();
         g.setColor(1.0F, 1.0F, 1.0F, (CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .35F : .85F) * d);
         g.blit(DAZE, 0, 0, 0, 0.0F, 0.0F, w, h, w, h);
         g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
         RenderSystem.disableBlend();
      }
   }

   private ClientFightEffects() {
   }
}
