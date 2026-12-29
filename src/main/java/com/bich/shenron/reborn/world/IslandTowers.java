package com.bich.shenron.reborn.world;

import com.bich.shenron.reborn.BEDConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;

public final class IslandTowers {
   public static final int MAX_REACH = 16;
   private static final BlockState OBS = Blocks.OBSIDIAN.defaultBlockState();
   private static final BlockState CRY = Blocks.CRYING_OBSIDIAN.defaultBlockState();
   private static final BlockState BRICK = Blocks.END_STONE_BRICKS.defaultBlockState();
   private static final BlockState PURPUR = Blocks.PURPUR_BLOCK.defaultBlockState();
   private static final BlockState PILLAR = Blocks.PURPUR_PILLAR.defaultBlockState();
   private static final int FALLBACK_GROUND = 60;

   private IslandTowers() {
   }

   public static void decorate(LevelAccessor level, EndSpike spike) {
      if (BEDConfig.on(BEDConfig.ISLAND_TOWERS)) {
         Map<BlockPos, BlockState> shape = shape(spike, ground(level, spike), BEDConfig.on(BEDConfig.ISLAND_SHARDS));

         for (Entry<BlockPos, BlockState> e : shape.entrySet()) {
            BlockState old = level.getBlockState(e.getKey());
            if (old.isAir() || old.is(Blocks.OBSIDIAN) || old.is(Blocks.END_STONE))
               level.setBlock(e.getKey(), e.getValue(), 2);
         }
      }
   }

   static int ground(LevelAccessor level, EndSpike spike) {
      int r = spike.getRadius();
      int d = r + 8;
      int sum = 0;
      int found = 0;
      int[][] dirs = new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}};
      MutableBlockPos pos = new MutableBlockPos();

      for (int[] dir : dirs) {
         for (int y = spike.getHeight() - 10; y > level.getMinBuildHeight(); y--) {
            if (!level.getBlockState(pos.set(spike.getCenterX() + dir[0], y, spike.getCenterZ() + dir[1])).isAir()) {
               sum += y;
               found++;
               break;
            }
         }
      }

      return found == 0 ? 60 : Math.round((float)sum / found);
   }

   public static Map<BlockPos, BlockState> shape(EndSpike spike, int g, boolean shards) {
      IslandTowers.Shape s = new IslandTowers.Shape(spike);
      int r = spike.getRadius();
      int h = spike.getHeight();
      Random rnd = new Random(spike.getCenterX() * 341873128712L + spike.getCenterZ() * 132897987541L);
      plinth(s, r + 1, g, 1);
      int spirals = r >= 4 ? 4 : 3;

      for (int y = g - 3; y < h; y++) {
         double t = Math.max(0.0, (double)(y - g) / (h - g));
         int big = r + (int)Math.round(2.2 * Math.pow(1.0 - t, 1.6));
         int k = (y - g) % 12;
         boolean band = y > g + 6 && y < h - 6;
         boolean ring = band && k < 2;
         boolean ringEdge = band && (k == 2 || k == 11);

         for (int dx = -big; dx <= big; dx++) {
            for (int dz = -big; dz <= big; dz++) {
               if (in(dx, dz, big)) {
                  boolean surface = !in(dx, dz, big - 1);
                  double f = Math.atan2(dz, dx) / (Math.PI * 2) * spirals - (y - g) / 16.0;
                  f -= Math.floor(f);
                  BlockState b = OBS;
                  if (surface && y > g + 4 && (f < 0.09 || f > 0.91)) {
                     b = CRY;
                  }

                  if (surface && ring) {
                     b = PILLAR;
                  }

                  if (surface && ringEdge) {
                     b = BRICK;
                  }

                  s.set(dx, y, dz, b);
               }
            }
         }
      }

      for (int y = h - 4; y < h; y++) {
         int big = y >= h - 2 ? r + 2 : r + 1;

         for (int dx = -big; dx <= big; dx++) {
            for (int dz = -big; dz <= big; dz++) {
               if (in(dx, dz, big) && !in(dx, dz, r)) {
                  s.set(dx, y, dz, y == h - 3 ? CRY : (y == h - 1 ? PURPUR : OBS));
               }
            }
         }
      }

      int n = r >= 4 ? 6 : (r == 3 ? 5 : 4);
      double size = r >= 4 ? 1.35 : (r == 3 ? 1.1 : 0.9);

      for (int i = 0; i < n; i++) {
         double a = (Math.PI * 2) * i / n + 0.3;
         curve(s, a, r + 1.5, h - 3, r + 6.0 * size, h + 4.0 * size, 3.4, h + 9.0 * size, 1.4 * size, 0.45, OBS, PURPUR, CRY);
      }

      if (shards) {
         for (int i = 0; i < r * 3 + 4; i++) {
            double a = rnd.nextDouble() * Math.PI * 2.0;
            double d = r + 5 + rnd.nextDouble() * 4.0;
            int x = (int)Math.round(Math.cos(a) * d);
            int z = (int)Math.round(Math.sin(a) * d);
            int y = h - 8 + rnd.nextInt(12);
            double c = rnd.nextDouble();
            s.set(x, y, z, c < 0.3 ? CRY : (c < 0.55 ? PURPUR : OBS));
            if (rnd.nextDouble() < 0.5) {
               s.set(x, y + 1, z, OBS);
            }

            if (rnd.nextDouble() < 0.3) {
               s.set(x + 1, y, z, OBS);
            }
         }
      }

      return s.blocks;
   }

   private static void plinth(IslandTowers.Shape s, int r, int g, int extra) {
      int out = r + 4 + extra;

      for (int dx = -out; dx <= out; dx++) {
         for (int dz = -out; dz <= out; dz++) {
            if (in(dx, dz, out)) {
               for (int y = g - 3; y <= g; y++) {
                  s.set(dx, y, dz, BRICK);
               }
            }

            for (int step = 0; step < 3 + extra; step++) {
               if (in(dx, dz, r + 3 + extra - step)) {
                  s.set(dx, g + 1 + step, dz, step == 2 + extra ? PURPUR : (step == 1 + extra ? PILLAR : BRICK));
               }
            }
         }
      }
   }

   private static void curve(
      IslandTowers.Shape s,
      double a,
      double d0,
      double y0,
      double d1,
      double y1,
      double d2,
      double y2,
      double th0,
      double th1,
      BlockState body,
      BlockState band,
      BlockState tip
   ) {
      double ca = Math.cos(a);
      double sa = Math.sin(a);

      for (int i = 0; i <= 60; i++) {
         double t = i / 60.0;
         double u = 1.0 - t;
         double d = u * u * d0 + 2.0 * u * t * d1 + t * t * d2;
         double y = u * u * y0 + 2.0 * u * t * y1 + t * t * y2;
         blob(s, 0.5 + ca * d, y, 0.5 + sa * d, th0 + (th1 - th0) * t, t > 0.75 ? tip : (t > 0.55 ? band : body));
      }
   }

   private static void blob(IslandTowers.Shape s, double x, double y, double z, double rad, BlockState state) {
      int r = (int)Math.ceil(rad);

      for (int dx = -r; dx <= r; dx++) {
         for (int dy = -r; dy <= r; dy++) {
            for (int dz = -r; dz <= r; dz++) {
               int bx = (int)Math.floor(x) + dx;
               int by = (int)Math.floor(y) + dy;
               int bz = (int)Math.floor(z) + dz;
               double ex = bx + 0.5 - x;
               double ey = by + 0.5 - y;
               double ez = bz + 0.5 - z;
               if (ex * ex + ey * ey + ez * ez <= rad * rad + 0.25) {
                  s.set(bx, by, bz, state);
               }
            }
         }
      }
   }

   static boolean in(int dx, int dz, int r) {
      return dx * dx + dz * dz <= r * r + 1;
   }

   public static String selfTest() {
      int total = 0;
      int bad = 0;

      for (int size = 0; size < 10; size++) {
         int x = (int)Math.floor(42.0 * Math.cos(2.0 * (-Math.PI + (Math.PI / 10) * size)));
         int z = (int)Math.floor(42.0 * Math.sin(2.0 * (-Math.PI + (Math.PI / 10) * size)));
         EndSpike spike = new EndSpike(x, z, 2 + size / 3, 76 + size * 3, size == 1 || size == 2);

         for (BlockPos p : shape(spike, 61, true).keySet()) {
            total++;
            int dx = p.getX() - x;
            int dz = p.getZ() - z;
            if (Math.abs(dx) > 16 || Math.abs(dz) > 16 || Math.abs(dx) <= 2 && Math.abs(dz) <= 2 && p.getY() >= spike.getHeight()) {
               bad++;
            }
         }
      }

      return "tower blocks=" + total + ", out of bounds=" + bad;
   }

   private static final class Shape {
      final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
      final int cx;
      final int cz;
      final int top;

      Shape(EndSpike spike) {
         this.cx = spike.getCenterX();
         this.cz = spike.getCenterZ();
         this.top = spike.getHeight();
      }

      void set(int dx, int y, int dz, BlockState state) {
         if (Math.abs(dx) <= 16 && Math.abs(dz) <= 16) {
            if (Math.abs(dx) > 2 || Math.abs(dz) > 2 || y < this.top) {
               this.blocks.put(new BlockPos(this.cx + dx, y, this.cz + dz), state);
            }
         }
      }
   }
}
