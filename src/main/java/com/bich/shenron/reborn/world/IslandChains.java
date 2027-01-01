package com.bich.shenron.reborn.world;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.network.ChainBreakPayload;
import com.bich.shenron.reborn.monster.BEDAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public final class IslandChains {
   public static final float PIECE = 2.0F;
   public static final float HALF_WIDTH = 0.1875F;
   public static final double CRYSTAL_TIE = 1.0;
   private static final double SAG = 0.06;

   private IslandChains() {
   }

   public static boolean isTowerCrystal(BlockGetter level, EndCrystal crystal) {
      if (level instanceof ServerLevel server) return EternityArena.get(server).isOwned(crystal);
      return anchor(crystal) != null;
   }

   public static @Nullable BlockPos anchor(EndCrystal crystal) {
      Long state = crystal.getExistingDataOrNull(BEDAttachments.CHAIN_ANCHOR);
      return state == null || state == Long.MIN_VALUE ? null : BlockPos.of(state);
   }

   public static Vec3 landing(BlockPos anchor) {
      return new Vec3(anchor.getX() + 0.5, anchor.getY() + 1.0, anchor.getZ() + 0.5);
   }

   public static float[] curve(Vec3 from, Vec3 to) {
      double sag = 0.06 * Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
      double[] px = new double[65];
      double[] py = new double[65];
      double[] pz = new double[65];
      double[] len = new double[65];

      for (int i = 0; i <= 64; i++) {
         double t = i / 64.0;
         px[i] = from.x + (to.x - from.x) * t;
         py[i] = from.y + (to.y - from.y) * t - sag * 4.0 * t * (1.0 - t);
         pz[i] = from.z + (to.z - from.z) * t;
         if (i > 0) {
            len[i] = len[i - 1]
               + Math.sqrt((px[i] - px[i - 1]) * (px[i] - px[i - 1]) + (py[i] - py[i - 1]) * (py[i] - py[i - 1]) + (pz[i] - pz[i - 1]) * (pz[i] - pz[i - 1]));
         }
      }

      double total = len[64];
      int pieces = Math.max(1, (int)Math.ceil(total / 2.0 - 1.0E-6));
      float[] out = new float[(pieces + 1) * 3];
      int j = 1;

      for (int k = 0; k <= pieces; k++) {
         double s = Math.min(k * 2.0, total);

         while (j < 64 && len[j] < s) {
            j++;
         }

         double span = len[j] - len[j - 1];
         double f = span < 1.0E-9 ? 0.0 : (s - len[j - 1]) / span;
         out[k * 3] = (float)(px[j - 1] + (px[j] - px[j - 1]) * f);
         out[k * 3 + 1] = (float)(py[j - 1] + (py[j] - py[j - 1]) * f);
         out[k * 3 + 2] = (float)(pz[j - 1] + (pz[j] - pz[j - 1]) * f);
      }

      return out;
   }

   public static void onCrystalDestroyed(ServerLevel level, EndCrystal crystal) {
      var anchor = anchor(crystal);
      if (anchor != null && BEDConfig.on(BEDConfig.ISLAND_CHAINS) && isTowerCrystal(level, crystal)) {
         PacketDistributor.sendToPlayersNear(level, null, crystal.getX(), crystal.getY(), crystal.getZ(), 240,
                 new ChainBreakPayload(crystal.getX(), crystal.getY(), crystal.getZ(), anchor.asLong()));
      }
   }

   public static String selfTest() {
      Vec3 from = new Vec3(60.5, 95.0, 0.5);
      Vec3 to = new Vec3(7.5, 65.0, 0.5);
      float[] c = curve(from, to);
      int n = c.length / 3;
      boolean ends = Math.abs(c[0] - from.x) < 0.001 && Math.abs(c[(n - 1) * 3] - to.x) < 0.001 && Math.abs(c[(n - 1) * 3 + 1] - to.y) < 0.001;
      double longest = 0.0;
      double lowestGap = 0.0;

      for (int i = 1; i < n; i++) {
         double dx = c[i * 3] - c[i * 3 - 3];
         double dy = c[i * 3 + 1] - c[i * 3 - 2];
         double dz = c[i * 3 + 2] - c[i * 3 - 1];
         longest = Math.max(longest, Math.sqrt(dx * dx + dy * dy + dz * dz));
         double t = (from.x - c[i * 3]) / (from.x - to.x);
         lowestGap = Math.max(lowestGap, from.y + (to.y - from.y) * t - c[i * 3 + 1]);
      }

      int[] east = IslandAltar.anchorOffset(60.0, 0.0);
      int[] north = IslandAltar.anchorOffset(0.0, -60.0);
      return "chain pieces="
         + (n - 1)
         + ", ends ok="
         + ends
         + ", longest piece="
         + String.format("%.2f", longest)
         + ", sag="
         + String.format("%.1f", lowestGap)
         + ", anchors east="
         + east[0]
         + ","
         + east[1]
         + " north="
         + north[0]
         + ","
         + north[1];
   }
}
