package com.bich.shenron.odm;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;

public class ODMSoundManager {
   private static final Map<UUID, FadingLoopSound> gasBoostSounds = new HashMap<>();
   private static final Map<UUID, FadingLoopSound> flightSounds = new HashMap<>();
   private static final Map<UUID, FadingLoopSound> reelingSounds = new HashMap<>();
   private static final Map<Integer, FadingLoopSound> remoteGasBoostSounds = new HashMap<>();
   private static final Map<Integer, FadingLoopSound> remoteFlightSounds = new HashMap<>();
   private static final Map<Integer, FadingLoopSound> remoteReelingSounds = new HashMap<>();

   public static void playLocalOneShot(SoundEvent sound, float volume, float pitch) {
      Minecraft.getInstance().getSoundManager().play(new ODMSoundManager.LocalOneShot(sound, volume, pitch));
   }

   private static boolean isDead(FadingLoopSound sound) {
      return sound.isStopped() || !Minecraft.getInstance().getSoundManager().isActive(sound);
   }

   static void playGasBoostSound(LocalPlayer player, float pressure) {
      playLocalLoop(gasBoostSounds, player, OdmItems.sound("gas_boost"), 0.25F + 0.75F * pressure,
            (0.82F + pressure * 0.25F) * ODMTickHandler.getRemoteODMPitch(player), 0.1F, 0.1F);
   }

   public static void stopGasBoostSound(LocalPlayer player) {
      FadingLoopSound sound = gasBoostSounds.get(player.getUUID());
      if (sound != null) {
         if (sound.isStopped()) {
            gasBoostSounds.remove(player.getUUID());
         } else if (!sound.isStopping()) {
            sound.fadeOut();
         }
      }
   }

   static void playFlightSound(LocalPlayer player, float pitch) {
      var data = RemoteHookTracker.getHookData(player.getId());
      if (data != null && data.reeling && !data.perching && reelingMoving(player, reelingSounds.get(player.getUUID()))) {
         playLocalLoop(reelingSounds, player, OdmItems.sound("odm_reeling"), speedVolume(player), pitch * reelingPitch(player), 0.1F, 0.05F);
      } else {
         var state = ODMAdvancedPrediction.state();
         double tension = Math.max(state.left() == null ? 0 : state.left().tension(), state.right() == null ? 0 : state.right().tension());
         if (tension > .06) playLocalLoop(reelingSounds, player, OdmItems.sound("odm_reeling"),
               (float) Math.min(.34, tension * .8), .62F + pitch * .18F, .08F, .05F);
         else stopLocalLoop(reelingSounds, player);
      }
      if (ODMNetworking.advancedProfile()) {
         var mode = ODMAdvancedPrediction.state().mode();
         if (mode == ODMAdvancedPhysics.Mode.DIVE) pitch *= 1.14F;
         if (mode == ODMAdvancedPhysics.Mode.BRAKE) pitch *= .86F;
      }
      playLocalLoop(flightSounds, player, OdmItems.sound("odm_flight"), speedVolume(player), pitch, 0.1F, 0.05F);
   }

   private static float speedVolume(Entity entity) {
      return 0.18F + 0.55F * (float) Math.clamp(actualSpeed(entity) / 2.4, 0, 1);
   }

   public static void stopFlightSound(LocalPlayer player) {
      stopLocalLoop(reelingSounds, player);
      FadingLoopSound sound = flightSounds.get(player.getUUID());
      if (sound != null) {
         if (sound.isStopped()) {
            flightSounds.remove(player.getUUID());
         } else if (!sound.isStopping()) {
            sound.fadeOut();
         }
      }
   }

   public static void stopAllSounds(LocalPlayer player) {
      Minecraft mc = Minecraft.getInstance();
      FadingLoopSound gasSound = gasBoostSounds.remove(player.getUUID());
      if (gasSound != null && !gasSound.isStopped()) {
         mc.getSoundManager().stop(gasSound);
      }

      FadingLoopSound flightSound = flightSounds.remove(player.getUUID());
      if (flightSound != null && !flightSound.isStopped()) {
         mc.getSoundManager().stop(flightSound);
      }

      FadingLoopSound reelingSound = reelingSounds.remove(player.getUUID());
      if (reelingSound != null && !reelingSound.isStopped()) {
         mc.getSoundManager().stop(reelingSound);
      }
   }

   private static double actualSpeed(Entity entity) {
      double dx = entity.getX() - entity.xo;
      double dy = entity.getY() - entity.yo;
      double dz = entity.getZ() - entity.zo;
      return Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   private static float reelingPitch(Entity entity) {
      float share = (float)Math.sqrt(Math.min(1.0, actualSpeed(entity) / 1.8));
      return 0.55F + 1.3499999F * share;
   }

   private static boolean reelingMoving(Entity entity, FadingLoopSound current) {
      boolean playing = current != null && !current.isStopped() && !current.isStopping();
      return actualSpeed(entity) > (playing ? 0.1 : 0.2);
   }

   private static void playLocalLoop(
      Map<UUID, FadingLoopSound> soundMap, LocalPlayer player, SoundEvent event, float volume, float pitch, float fadeIn, float fadeOut
   ) {
      FadingLoopSound existing = soundMap.get(player.getUUID());
      if (existing != null) {
         if (!isDead(existing)) {
            if (!existing.isStopping()) {
               existing.setTargetPitch(pitch); existing.setTargetVolume(volume);
               return;
            }

            existing.cancelFadeOut();
            existing.setTargetPitch(pitch); existing.setTargetVolume(volume);
            return;
         }

         soundMap.remove(player.getUUID());
      }

      FadingLoopSound sound = new FadingLoopSound(event, SoundSource.PLAYERS, volume, pitch, 0.0, 0.0, 0.0, fadeIn, fadeOut);
      Minecraft.getInstance().getSoundManager().play(sound);
      soundMap.put(player.getUUID(), sound);
   }

   private static void stopLocalLoop(Map<UUID, FadingLoopSound> soundMap, LocalPlayer player) {
      FadingLoopSound sound = soundMap.get(player.getUUID());
      if (sound != null) {
         if (sound.isStopped()) {
            soundMap.remove(player.getUUID());
         } else if (!sound.isStopping()) {
            sound.fadeOut();
         }
      }
   }

   public static void tickRemoteSounds() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null && mc.player != null) {
         Map<Integer, RemoteHookTracker.RemoteHookData> allHooks = RemoteHookTracker.getAllHooks();
         int localPlayerId = mc.player.getId();
         Set<Integer> activeIds = new HashSet<>();

         for (Entry<Integer, RemoteHookTracker.RemoteHookData> entry : allHooks.entrySet()) {
            int entityId = entry.getKey();
            if (entityId != localPlayerId) {
               RemoteHookTracker.RemoteHookData data = entry.getValue();
               Entity entity = mc.level.getEntity(entityId);
               if (entity != null && entity.distanceToSqr(mc.player) <= 56 * 56 && activeIds.size() < 8) {
                  activeIds.add(entityId);
                  boolean hasLatchedHook = data.leftActive && !data.leftExtending && !data.leftRetracting
                     || data.rightActive && !data.rightExtending && !data.rightRetracting;
                  float remotePitch = ODMTickHandler.getRemoteODMPitch(entity);
                  if (data.flying && !entity.onGround() && actualSpeed(entity) > 0.2) {
                     playRemoteLoopSound(remoteFlightSounds, entityId, entity, OdmItems.sound("odm_flight"), speedVolume(entity), remotePitch, 0.1F, 0.05F);
                     if (data.reeling && hasLatchedHook && !data.perching && reelingMoving(entity, remoteReelingSounds.get(entityId))) {
                        playRemoteLoopSound(remoteReelingSounds, entityId, entity, OdmItems.sound("odm_reeling"), speedVolume(entity), remotePitch * reelingPitch(entity), 0.1F, 0.05F);
                     } else {
                        stopRemoteLoopSound(remoteReelingSounds, entityId);
                     }
                  } else {
                     stopRemoteLoopSound(remoteFlightSounds, entityId);
                     stopRemoteLoopSound(remoteReelingSounds, entityId);
                  }

                  if (data.gasPressure > 0.10F) {
                     float gasPitch = remotePitch * (0.83F + data.gasPressure * 0.25F);
                     playRemoteLoopSound(remoteGasBoostSounds, entityId, entity, OdmItems.sound("gas_boost"), 0.25F + 0.75F * data.gasPressure, gasPitch, 0.1F, 0.1F);
                  } else {
                     stopRemoteLoopSound(remoteGasBoostSounds, entityId);
                  }
               }
            }
         }

         cleanupRemoteSounds(remoteFlightSounds, activeIds);
         cleanupRemoteSounds(remoteReelingSounds, activeIds);
         cleanupRemoteSounds(remoteGasBoostSounds, activeIds);
      }
   }

   private static void playRemoteLoopSound(
      Map<Integer, FadingLoopSound> soundMap, int entityId, Entity entity, SoundEvent sound, float volume, float pitch, float fadeIn, float fadeOut
   ) {
      FadingLoopSound existingSound = soundMap.get(entityId);
      if (existingSound != null) {
         if (!isDead(existingSound)) {
            if (!existingSound.isStopping()) {
               existingSound.setTargetPitch(pitch); existingSound.setTargetVolume(volume);
               return;
            }

            existingSound.cancelFadeOut();
            existingSound.setTargetPitch(pitch); existingSound.setTargetVolume(volume);
            return;
         }

         soundMap.remove(entityId);
      }

      Minecraft mc = Minecraft.getInstance();
      FadingLoopSound newSound = new FadingLoopSound(sound, SoundSource.PLAYERS, volume, pitch, entity, fadeIn, fadeOut, 80.0);
      mc.getSoundManager().play(newSound);
      soundMap.put(entityId, newSound);
   }

   private static void stopRemoteLoopSound(Map<Integer, FadingLoopSound> soundMap, int entityId) {
      FadingLoopSound sound = soundMap.get(entityId);
      if (sound != null) {
         if (sound.isStopped()) {
            soundMap.remove(entityId);
         } else if (!sound.isStopping()) {
            sound.fadeOut();
         }
      }
   }

   private static void cleanupRemoteSounds(Map<Integer, FadingLoopSound> soundMap, Set<Integer> activeIds) {
      Minecraft mc = Minecraft.getInstance();
      Iterator<Entry<Integer, FadingLoopSound>> it = soundMap.entrySet().iterator();

      while (it.hasNext()) {
         Entry<Integer, FadingLoopSound> entry = it.next();
         if (!activeIds.contains(entry.getKey())) {
            if (!entry.getValue().isStopped()) {
               mc.getSoundManager().stop((SoundInstance)entry.getValue());
            }

            it.remove();
         }
      }
   }

   public static void clearAllRemoteSounds() {
      Minecraft mc = Minecraft.getInstance();

      for (FadingLoopSound sound : remoteFlightSounds.values()) {
         if (!sound.isStopped()) {
            mc.getSoundManager().stop(sound);
         }
      }

      remoteFlightSounds.clear();

      for (FadingLoopSound sound : remoteReelingSounds.values()) {
         if (!sound.isStopped()) {
            mc.getSoundManager().stop(sound);
         }
      }

      remoteReelingSounds.clear();

      for (FadingLoopSound sound : remoteGasBoostSounds.values()) {
         if (!sound.isStopped()) {
            mc.getSoundManager().stop(sound);
         }
      }

      remoteGasBoostSounds.clear();
   }

   private static class LocalOneShot extends AbstractSoundInstance {
      protected LocalOneShot(SoundEvent sound, float volume, float pitch) {
         super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
         this.volume = volume;
         this.pitch = pitch;
         this.attenuation = Attenuation.NONE;
         this.relative = true;
      }
   }

}
