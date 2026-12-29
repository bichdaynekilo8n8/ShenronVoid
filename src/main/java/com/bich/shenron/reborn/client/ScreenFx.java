package com.bich.shenron.reborn.client;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.client.renderer.CinematicPost;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import com.bich.shenron.reborn.effects.ScreenFxCurve;
import com.bich.shenron.reborn.network.ScreenFxPayload;
import com.bich.shenron.reborn.network.ShakePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

public final class ScreenFx {
   private static final int MAX_HITS = 16;
   private static final List<ScreenFx.Hit> HITS = new ArrayList<>();
   private static long lastGlitch = -4611686018427387904L;

   private static ClientLevel world;

   private static long clock(Minecraft mc) {
      return 50L * mc.level.getGameTime() + (long)(50 * mc.getTimer().getGameTimeDeltaPartialTick(false));
   }

   private ScreenFx() {
   }

   public static void onSound(PlaySoundEvent event) {
      SoundInstance sound = event.getSound();
      if (sound != null && EpicBossBar.fighting()) {
         byte kind = kindOf(sound.getLocation());
         if (kind >= 0) {
            Vec3 at = sound.isRelative() ? null : new Vec3(sound.getX(), sound.getY(), sound.getZ());
            add(kind, at);
         }
      }
   }

   static byte kindOf(ResourceLocation id) {
      String path = id.getPath();
      if (id.getNamespace().equals("minecraft")) {
         if (path.startsWith("entity.ender_dragon.")) {
            String what = path.substring("entity.ender_dragon.".length());
            if (what.equals("flap")) {
               return -1;
            }

            return (byte)(!what.equals("growl") && !what.equals("ambient") && !what.equals("death") ? 3 : 0);
         }

         if (path.equals("entity.generic.explode") || path.equals("entity.dragon_fireball.explode")) {
            return 2;
         }
      } else if (id.getNamespace().equals("betterenderdragon") && path.equals("plasma_burst")) {
         return 2;
      }

      return -1;
   }

   public static void onPayload(ScreenFxPayload payload) {
      add(payload.kind(), new Vec3(payload.x(), payload.y(), payload.z()));
   }

   private static void add(byte kind, Vec3 at) {
      Minecraft mc = Minecraft.getInstance();
      if (!CinematicRenderPipeline.mainView() || mc.level == null) return;
      if (world != mc.level) {
         reset();
         world = mc.level;
      }
      if (mc.player != null && BEDConfig.on(BEDConfig.SCREEN_FX)) {
         double dist = at == null ? 0.0 : mc.player.getEyePosition().distanceTo(at);
         float scale = ScreenFxCurve.distanceScale(kind, dist);
         if (!(scale <= 0.0F)) {
            long now = clock(mc);
            boolean glitch = false;
            if (kind == 2 && dist <= 20.0 && now - lastGlitch >= 3500L) {
               glitch = true;
               lastGlitch = now;
            }

            HITS.removeIf(h -> now - h.start() >= ScreenFxCurve.duration(h.kind()));
            if (HITS.size() >= MAX_HITS) {
               HITS.remove(0);
            }

            HITS.add(new ScreenFx.Hit(kind, now, scale, glitch));
            if (BEDConfig.on(BEDConfig.DRAGON_CAMERA_SHAKE)) {
               CameraShake.start(new ShakePayload(ScreenFxCurve.shake(kind) * scale, ScreenFxCurve.shakeTicks(kind)));
            }
         }
      }
   }

   public static void render() {
      if (world != null && world != Minecraft.getInstance().level) reset();
      if (!HITS.isEmpty()) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.level != null && mc.player != null && BEDConfig.on(BEDConfig.SCREEN_FX)) {
            long now = clock(mc);
            float strength = 0.0F;
            float glitch = 0.0F;

            for (ScreenFx.Hit hit : HITS) {
               long ms = now - hit.start();
               strength = Math.max(strength, ScreenFxCurve.strength(hit.kind(), ms) * hit.scale());
               if (hit.glitch()) {
                  glitch = Math.max(glitch, ScreenFxCurve.glitch(hit.kind(), ms) * hit.scale());
               }
            }

            HITS.removeIf(h -> now - h.start() >= ScreenFxCurve.duration(h.kind()));
            float scale = (float)BEDConfig.num(BEDConfig.SCREEN_FX_STRENGTH) * ((Double)mc.options.screenEffectScale().get()).floatValue();
            boolean reduced = CovenantClientConfig.REDUCED.get() || CovenantClientConfig.REALITY_REDUCED_FLASH.get();
            strength = Math.min(.06F, strength * scale * (reduced ? .4F : 1));
            glitch = reduced ? 0 : Math.min(.3F, glitch * scale);
            if (strength >= 1.0E-4F || glitch > 0)
               CinematicPost.dragon(strength, glitch, (float)(now / 50L % 1000L));
         } else HITS.clear();
      }
   }

   public static void reset() {
      HITS.clear();
      world = null;
      lastGlitch = Long.MIN_VALUE / 2;
   }

   private record Hit(byte kind, long start, float scale, boolean glitch) {}
}
