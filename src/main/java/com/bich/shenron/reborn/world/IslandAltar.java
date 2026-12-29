package com.bich.shenron.reborn.world;

import com.bich.shenron.reborn.BEDConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;

public final class IslandAltar {
   public static final double ANCHOR_RADIUS = 7.0;
   private static final BlockState OBS = Blocks.OBSIDIAN.defaultBlockState();
   private static final BlockState CRY = Blocks.CRYING_OBSIDIAN.defaultBlockState();
   private static final BlockState BRICK = Blocks.END_STONE_BRICKS.defaultBlockState();
   private static final BlockState PURPUR = Blocks.PURPUR_BLOCK.defaultBlockState();
   private static final BlockState AIR = Blocks.AIR.defaultBlockState();

   private IslandAltar() {
   }

   public static void place(ServerLevel level, BlockPos portal) {
      if (BEDConfig.on(BEDConfig.ISLAND_ALTAR)) {
         for (Entry<BlockPos, BlockState> e : shape(portal, SpikeFeature.getSpikesForLevel(level)).entrySet()) {
            BlockState now = level.getBlockState(e.getKey());
            boolean ok = e.getValue().isAir() ? now.is(Blocks.END_STONE) : replaceable(now);
            if (ok && now != e.getValue()) {
               level.setBlock(e.getKey(), e.getValue(), 3);
            }
         }
      }
   }

   private static boolean replaceable(BlockState state) {
      return state.isAir()
         || state.is(Blocks.END_STONE)
         || state.is(Blocks.END_STONE_BRICKS)
         || state.is(Blocks.PURPUR_BLOCK)
         || state.is(Blocks.OBSIDIAN)
         || state.is(Blocks.CRYING_OBSIDIAN)
         || state.is(Blocks.SOUL_SOIL)
         || state.is(Blocks.SOUL_FIRE)
         || state.is(Blocks.FIRE);
   }

   public static Map<BlockPos, BlockState> shape(BlockPos portal, List<EndSpike> spikes) {
      Map<BlockPos, BlockState> out = new LinkedHashMap<>();
      int px = portal.getX();
      int pz = portal.getZ();
      int g = portal.getY();

      for (int x = -12; x <= 12; x++) {
         for (int z = -12; z <= 12; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (!(d > 12.3) && !(d < 3.5)) {
               if (d <= 4.6) {
                  for (int y = g - 2; y <= g; y++) {
                     out.put(new BlockPos(px + x, y, pz + z), BRICK);
                  }

                  for (int y = g + 1; y <= g + 7; y++) {
                     out.put(new BlockPos(px + x, y, pz + z), AIR);
                  }
               } else {
                  boolean spoke = false;
                  if (d > 7.4) {
                     for (EndSpike spike : spikes) {
                        double diff = Math.atan2(z, x) - Math.atan2(spike.getCenterZ() - pz, spike.getCenterX() - px);
                        diff = Math.atan2(Math.sin(diff), Math.cos(diff));
                        if (Math.abs(diff) * d < 0.75) {
                           spoke = true;
                        }
                     }
                  }

                  BlockState floor = d > 11.3 ? OBS : (!(d > 10.4) && !spoke ? BRICK : PURPUR);

                  for (int y = g - 2; y <= g; y++) {
                     out.put(new BlockPos(px + x, y, pz + z), floor);
                  }

                  for (int y = g + 1; y <= g + 7; y++) {
                     out.put(new BlockPos(px + x, y, pz + z), AIR);
                  }

                  if (d <= 7.4) {
                     out.put(new BlockPos(px + x, g + 1, pz + z), d > 6.6 ? PURPUR : (d < 5.5 ? CRY : BRICK));
                  }
               }
            }
         }
      }

      for (EndSpike spike : spikes) {
         out.put(anchor(portal, spike), CRY);
      }

      int[] signs = new int[]{-1, 1};

      for (int sx : signs) {
         for (int sz : signs) {
            int x = px + sx * 8;
            int z = pz + sz * 8;

            for (int y = g + 1; y <= g + 5; y++) {
               out.put(new BlockPos(x, y, z), y == g + 3 ? CRY : OBS);
            }

            out.put(new BlockPos(x, g + 6, z), Blocks.SOUL_SOIL.defaultBlockState());
            out.put(new BlockPos(x, g + 7, z), Blocks.SOUL_FIRE.defaultBlockState());

            for (int y = g + 1; y <= g + 2; y++) {
               out.put(new BlockPos(x - sx, y, z), OBS);
               out.put(new BlockPos(x, y, z - sz), OBS);
            }
         }
      }

      return out;
   }

   public static BlockPos anchor(BlockPos portal, EndSpike spike) {
      int[] o = anchorOffset(spike.getCenterX() - portal.getX(), spike.getCenterZ() - portal.getZ());
      return new BlockPos(portal.getX() + o[0], portal.getY() + 2, portal.getZ() + o[1]);
   }

   public static int[] anchorOffset(double dx, double dz) {
      double a = Math.atan2(dz, dx);
      return new int[]{(int)Math.round(Math.cos(a) * 7.0), (int)Math.round(Math.sin(a) * 7.0)};
   }

   public static String selfTest() {
      BlockPos portal = new BlockPos(0, 62, 0);
      int total = 0;
      int onPortal = 0;
      List<EndSpike> spikes = new ArrayList<>();

      for (int i = 0; i < 10; i++) {
         spikes.add(
            new EndSpike(
               (int)Math.floor(42.0 * Math.cos(2.0 * (-Math.PI + (Math.PI / 10) * i))),
               (int)Math.floor(42.0 * Math.sin(2.0 * (-Math.PI + (Math.PI / 10) * i))),
               3,
               85,
               false
            )
         );
      }

      for (BlockPos p : shape(portal, spikes).keySet()) {
         total++;
         if (p.getX() * p.getX() + p.getZ() * p.getZ() < 12.25) {
            onPortal++;
         }
      }

      return "altar blocks=" + total + ", on portal=" + onPortal;
   }
}
