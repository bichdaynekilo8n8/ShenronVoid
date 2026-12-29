package com.bich.shenron.odm;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;

public class BladeBlockTracker {
   private static final Map<UUID, Boolean> blockingPlayers = new HashMap<>();
   private static final Map<UUID, Long> blockCooldowns = new HashMap<>();
   private static final ResourceLocation BLOCK_SPEED_ID = ResourceLocation.fromNamespaceAndPath("shenronvoid", "blade_block_slowdown");

   public static void setBlocking(ServerPlayer player, boolean blocking) {
      UUID uuid = player.getUUID();
      if (blocking) {
         if (isOnCooldown(player)) {
            return;
         }

         blockingPlayers.put(uuid, true);
         applySlowdown(player);
      } else {
         blockingPlayers.remove(uuid);
         removeSlowdown(player);
      }
   }

   public static boolean isBlocking(ServerPlayer player) {
      return blockingPlayers.getOrDefault(player.getUUID(), false);
   }

   public static boolean isOnCooldown(ServerPlayer player) {
      Long cooldownEnd = blockCooldowns.get(player.getUUID());
      return cooldownEnd == null ? false : player.getServer().getTickCount() < cooldownEnd;
   }

   public static void breakBlock(ServerPlayer player) {
      UUID uuid = player.getUUID();
      blockingPlayers.remove(uuid);
      removeSlowdown(player);
      blockCooldowns.put(uuid, player.getServer().getTickCount() + 60L);
   }

   private static void applySlowdown(ServerPlayer player) {
      if (player.onGround()) {
         AttributeInstance speedAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
         if (speedAttr != null && !speedAttr.hasModifier(BLOCK_SPEED_ID)) {
            speedAttr.addTransientModifier(new AttributeModifier(BLOCK_SPEED_ID, -0.35, Operation.ADD_MULTIPLIED_TOTAL));
         }
      }
   }

   private static void removeSlowdown(ServerPlayer player) {
      AttributeInstance speedAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
      if (speedAttr != null) {
         speedAttr.removeModifier(BLOCK_SPEED_ID);
      }
   }

   public static void updateSlowdown(ServerPlayer player) {
      if (isBlocking(player) && player.onGround()) applySlowdown(player);
      else removeSlowdown(player);
   }

   public static void onPlayerDisconnect(UUID uuid) {
      blockingPlayers.remove(uuid);
      blockCooldowns.remove(uuid);
   }
}
