package com.bich.shenron.reborn.client;

import com.bich.shenron.reborn.network.ShakePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles;

public final class CameraShake {
   private static final float MAX_DEGREES = 2.5F;
   private static float strength;
   private static long startTick;
   private static int ticks;

   static void reset() { ticks = 0; strength = 0; }
   private CameraShake() {
   }

   public static void start(ShakePayload payload) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null) {
         long now = mc.level.getGameTime();
         float left = remaining(now, 0.0F);
         if (payload.strength() >= left) {
            strength = payload.strength();
            startTick = now;
            ticks = Math.max(1, payload.ticks());
         }
      }
   }

   private static float remaining(long now, float partialTick) {
      if (ticks <= 0) {
         return 0.0F;
      }

      float t = ((float)(now - startTick) + partialTick) / ticks;
      return !(t >= 1.0F) && !(t < 0.0F) ? strength * (1.0F - t) * (1.0F - t) : 0.0F;
   }

   public static void onCamera(ComputeCameraAngles event) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null && ticks > 0) {
         float partial = (float)event.getPartialTick();
         float s = remaining(mc.level.getGameTime(), partial) * 2.5F;
         if (s <= 0.0F) {
            ticks = 0;
         } else {
            float time = ((float)mc.level.getGameTime() + partial) * 2.1F;
            event.setYaw(event.getYaw() + Mth.sin(time * 3.1F) * s);
            event.setPitch(event.getPitch() + Mth.sin(time * 4.3F + 1.3F) * s);
            event.setRoll(event.getRoll() + Mth.sin(time * 2.7F + 2.1F) * s * 0.8F);
         }
      }
   }
}
