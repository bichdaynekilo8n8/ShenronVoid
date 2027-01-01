package com.bich.shenron.reborn.monster;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.entity.SkyBeam;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class DragonLaserRain {
   private static final double SPACING = 4.0;
   private static final int MAX_RISE = 10;
   private static final int TRIES = 8;

   private DragonLaserRain() {
   }

   private static boolean on(EnderDragon dragon) {
      return BEDConfig.on(BEDConfig.DRAGON_RAIN) && DragonPhase3.active(dragon) && !DragonPhase3.inTransition(dragon) && !DragonPhase2.dying(dragon);
   }

   static void tick(EnderDragon dragon, ServerLevel level, ServerData data, long now) {
      if (!on(dragon)) {
         data.rainCredit = 0.0;
      } else {
         if (!data.rainStarted) {
            data.rainStarted = true;
            DragonSkills.debug(level, "laser_rain_start", null);
         }

         int count = advance(data, BEDConfig.num(BEDConfig.DRAGON_RAIN_RATE) / 20.0);

         for (int i = 0; i < count; i++) {
            spawn(dragon, level, data);
         }
      }
   }

   private static int advance(ServerData data, double perTick) {
      if (!Double.isFinite(data.rainCredit)) data.rainCredit = 0;
      data.rainCredit = Math.clamp(data.rainCredit,0,1) + perTick;
      if (data.rainCredit < 1) return 0;
      data.rainCredit -= 1;
      return 1;
   }

   static int spawnCount(ServerData data, double seconds) {
      double saved = data.rainCredit;
      data.rainCredit = 0.0;
      int total = 0;
      long ticks = Math.round(seconds * 20.0);

      for (long t = 0L; t < ticks; t++) {
         total += advance(data, BEDConfig.num(BEDConfig.DRAGON_RAIN_RATE) / 20.0);
      }

      data.rainCredit = saved;
      return total;
   }

   static @Nullable SkyBeam spawn(EnderDragon dragon, ServerLevel level, ServerData data) {
      var layout = com.bich.shenron.reborn.world.EternityArena.layout(level);
      double area = (layout == null ? BEDConfig.num(BEDConfig.DRAGON_RAIN_AREA) : layout.radius())
            - BEDConfig.num(BEDConfig.DRAGON_RAIN_RADIUS) - 1;
      if (area <= 0) return null;
      BlockPos anchor = layout == null ? net.minecraft.world.level.levelgen.feature.EndPodiumFeature.getLocation(dragon.getFightOrigin())
            : layout.podium();
      if (!ChunkAvailability.hasChunk(level, anchor)) return null;
      BlockPos podium = layout == null ? level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES,anchor) : anchor;
      int warning = (int)Math.round(BEDConfig.num(BEDConfig.DRAGON_RAIN_WARNING)*20);
      long now = level.getGameTime();
      ServerPlayer focus = data.ai.rainTarget(level,now,warning,area);
      double spacing = Math.max(SPACING, BEDConfig.num(BEDConfig.DRAGON_RAIN_RADIUS)*2+1);
      Vec3 center = Vec3.atBottomCenterOf(podium);
      if (focus == null && !data.ai.hasVisibleTargets() && !BEDConfig.on(BEDConfig.DRAGON_SHOWCASE)) return null;
      for (int i=0;i<TRIES;i++) {
         boolean targeted = i == 0 && focus != null && data.ai.canSee(dragon,focus);
         Vec3 aim;
         if (targeted) {
            aim = data.ai.predict(dragon,focus,warning).add(1.4*Math.sin(now),0,1.4*Math.cos(now));
         } else {
            // Golden angle distributes the remaining warnings across the existing arena.
            double angle = (now+i*13)*2.39996323;
            double r = area*Math.sqrt(Math.floorMod(now*37+i*31,101)/101.0);
            if (focus!=null) {
               // Keep one deterministic sector around a moving target empty for each wave.
               var approach=focus.position().subtract(center).multiply(1,0,1).normalize();
               var direction=new Vec3(Math.cos(angle),0,Math.sin(angle));
               if (direction.dot(approach)>.63) continue;
            }
            aim = center.add(Math.cos(angle)*r,0,Math.sin(angle)*r);
         }
         if (aim.subtract(center).horizontalDistanceSqr() > area*area) continue;
         Vec3 point = ground(level,aim.x,aim.z,podium.getY() + MAX_RISE);
         if (point==null || !data.ai.trackedBeamAllowed(point,spacing) || !data.ai.areaFree(point,spacing,now+warning)) continue;
         SkyBeam beam = new SkyBeam(level,dragon,point,warning,false);
         if (!level.addFreshEntity(beam)) return null;
         data.ai.track(beam);
         if (targeted) data.ai.support(focus,Action.RAIN,now,warning);
         return beam;
      }
      return null;
   }

   private static @Nullable Vec3 ground(ServerLevel level, double x, double z, int maxY) {
      if (!ChunkAvailability.hasChunk(level, BlockPos.containing(x,maxY,z))) return null;
      BlockPos top = level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(x, 0.0, z));
      return top.getY() > level.getMinBuildHeight() && top.getY() <= maxY ? new Vec3(x, top.getY(), z) : null;
   }
}
