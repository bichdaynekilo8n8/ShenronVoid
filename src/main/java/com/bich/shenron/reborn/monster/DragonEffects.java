package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.BEDSounds;
import com.bich.shenron.reborn.network.ScreenFxPayload;
import com.bich.shenron.reborn.network.ShakePayload;
import com.bich.shenron.reborn.network.BurstPayload;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class DragonEffects {
   private DragonEffects() {
   }

   private static void burst(ServerLevel level, Vec3 center, double radius, float scale, boolean plasma) {
      var payload = new BurstPayload(plasma, center.x, center.y, center.z, radius, scale);
      PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, 32 + radius, payload);
   }

   public static void shockwave(ServerLevel level, Vec3 center, double radius, float scale) {
      burst(level, center, radius, scale, false);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4.0F * scale, 0.6F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 3.0F, 0.4F);
   }

   public static void plasmaBurst(ServerLevel level, Vec3 center, double radius, float scale) {
      burst(level, center, radius, scale, true);
      level.playSound(null, center.x, center.y, center.z, (SoundEvent)BEDSounds.PLASMA_BURST.value(), SoundSource.HOSTILE, 3.0F * scale, 1.0F);
   }

   public static void shakePlayer(ServerPlayer player, float strength, int ticks) {
      if (BEDConfig.on(BEDConfig.DRAGON_CAMERA_SHAKE)) {
         PacketDistributor.sendToPlayer(player, new ShakePayload(strength, ticks), new CustomPacketPayload[0]);
      }
   }

   public static void shake(ServerLevel level, Vec3 center, double range, float strength, int ticks) {
      if (BEDConfig.on(BEDConfig.DRAGON_CAMERA_SHAKE)) {
         for (ServerPlayer player : level.players()) {
            double dist = player.position().distanceTo(center);
            if (dist <= range) {
               PacketDistributor.sendToPlayer(player, new ShakePayload((float)(strength * (1.0 - 0.6 * dist / range)), ticks), new CustomPacketPayload[0]);
            }
         }
      }
   }

   public static void screenFx(ServerLevel level, Vec3 center, byte kind) {
      for (ServerPlayer player : level.players()) {
         if (player.position().distanceToSqr(center) <= 4096.0) {
            PacketDistributor.sendToPlayer(player, new ScreenFxPayload(kind, center.x, center.y, center.z), new CustomPacketPayload[0]);
         }
      }
   }
}
