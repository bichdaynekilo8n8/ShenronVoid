package com.bich.shenron.reborn.client;

import com.bich.shenron.reborn.network.ZiplinePayload;
import com.bich.shenron.reborn.world.IslandChains;
import com.bich.shenron.reborn.world.Zipline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ZiplineClient {
   private static final double AIM = 0.7;

   private ZiplineClient() {
   }

   public static void onInteract(InteractionKeyMappingTriggered event) {
      if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND) {
         Minecraft mc = Minecraft.getInstance();
         LocalPlayer player = mc.player;
         if (player != null && mc.level != null && EpicBossBar.fighting() && Zipline.enabled(mc.level) && !player.isPassenger() && !player.isSpectator()) {
            double reach = player.blockInteractionRange() + 1.0;
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getViewVector(1.0F).scale(reach);
            double blocked = mc.hitResult != null && mc.hitResult.getType() != Type.MISS ? mc.hitResult.getLocation().distanceTo(eye) / reach : 1.0;
            EndCrystal best = null;
            double bestAt = Double.MAX_VALUE;

            var arena = com.bich.shenron.world.fracture.SovereignDomain.clientAt(player);
            double search = arena == null ? 32 : Math.min(248, arena.radius());
            for (EndCrystal crystal : mc.level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(search),
                    c -> IslandChains.anchor(c) != null)) {
               if (CrystalChains.chained(crystal)) {
                  Zipline.Plan plan = Zipline.plan(mc.level, crystal);
                  if (plan != null && plan.startFrom(player.position()) != 0) {
                     float[] p = IslandChains.curve(crystal.position().add(0.0, 1.0, 0.0), plan.anchorTop());

                     for (int i = 0; i + 5 < p.length; i += 3) {
                        double[] hit = Zipline.closest(eye, look, new Vec3(p[i], p[i + 1], p[i + 2]), new Vec3(p[i + 3], p[i + 4], p[i + 5]));
                        if (hit[0] <= 0.7 && hit[1] <= blocked + 0.05 && hit[1] < bestAt) {
                           bestAt = hit[1];
                           best = crystal;
                        }
                     }
                  }
               }
            }

            if (best != null) {
               event.setCanceled(true);
               event.setSwingHand(true);
               PacketDistributor.sendToServer(new ZiplinePayload(best.getId()), new CustomPacketPayload[0]);
            }
         }
      }
   }
}
