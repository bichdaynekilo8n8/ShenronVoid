package com.bich.shenron.reborn.world;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.mixin.reborn.EnderDragonFightAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.neoforged.neoforge.event.level.ExplosionEvent.Detonate;

public final class AltarGuard {
   private static final double RADIUS = 12.5;

   private AltarGuard() {
   }

   public static boolean inAltar(BlockPos pos, BlockPos portal) {
      int dy = pos.getY() - portal.getY();
      if (dy >= -2 && dy <= 7) {
         double dx = pos.getX() - portal.getX();
         double dz = pos.getZ() - portal.getZ();
         return dx * dx + dz * dz <= 156.25;
      } else {
         return false;
      }
   }

   public static void onDetonate(Detonate event) {
      if (event.getLevel() instanceof ServerLevel end && end.dimension() == Level.END) {
         var layout = EternityArena.layout(end);
         if (layout != null) event.getAffectedBlocks().removeIf(layout::contains);
      }
      if (event.getLevel() instanceof ServerLevel level
         && com.bich.shenron.reborn.BetterEnderDragon.active(level) && level.dimension() == Level.END
         && BEDConfig.on(BEDConfig.ISLAND_ALTAR)
         && BEDConfig.on(BEDConfig.ISLAND_ALTAR_PROTECTED)) {
         EndDragonFight fight = level.getDragonFight();
         BlockPos portal = fight == null ? null : ((EnderDragonFightAccessor)fight).betterenderdragon$exitPortalLocation();
         if (portal != null) {
            event.getAffectedBlocks().removeIf(pos -> inAltar(pos, portal));
         }
      }
   }

   public static String selfTest() {
      BlockPos portal = new BlockPos(0, 64, 0);
      return "altar guard: floor/edge/outside/above/below="
         + inAltar(new BlockPos(6, 63, 0), portal)
         + "/"
         + inAltar(new BlockPos(12, 62, 0), portal)
         + "/"
         + inAltar(new BlockPos(13, 64, 0), portal)
         + "/"
         + inAltar(new BlockPos(0, 72, 0), portal)
         + "/"
         + inAltar(new BlockPos(5, 61, 0), portal);
   }
}
