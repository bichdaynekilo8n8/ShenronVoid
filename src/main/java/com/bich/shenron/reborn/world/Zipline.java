package com.bich.shenron.reborn.world;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.entity.ZiplineHandle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

public final class Zipline {
   public static final double SPEED = 0.6;
   public static final int EASE = 10;
   public static final double HANG = 2.0;
   private static final double ALTAR_REACH = 6.0;
   private static final double TOWER_REACH = 9.0;

   private Zipline() {
   }

   public static boolean enabled(Level level) {
      return level.dimension() == Level.END && BEDConfig.on(BEDConfig.ISLAND_CHAINS) && BEDConfig.on(BEDConfig.ISLAND_ZIPLINE);
   }

   public static Zipline.@Nullable Plan plan(Level level, EndCrystal crystal) {
      BlockPos anchor = IslandChains.anchor(crystal);
      if (anchor == null || !ChunkAvailability.hasChunk(level, anchor) || !level.getBlockState(anchor).is(net.minecraft.world.level.block.Blocks.CRYING_OBSIDIAN)) {
         return null;
      } else {
         Vec3 top = IslandChains.landing(anchor);
         float[] chain = IslandChains.curve(crystal.position().add(0.0, 1.0, 0.0), top);
         int h = crystal.blockPosition().getY() - 1;
         double dx = top.x - crystal.getX();
         double dz = top.z - crystal.getZ();
         double d = Math.sqrt(dx * dx + dz * dz);
         if (d < 0.001) {
            return null;
         } else {
            dx /= d;
            dz /= d;
            Vec3 towerStand = findStand(level, crystal.getX(), crystal.getZ(), dx, dz, 3.0, 9.0, h + 1, h - 2, true);
            Vec3 altarStand = findStand(level, anchor.getX() + 0.5, anchor.getZ() + 0.5, -dx, -dz, 1.0, 4.0, anchor.getY() + 1, anchor.getY() - 2, false);
            if (towerStand != null && altarStand != null) {
               Zipline.Route route = route(chain, crystal.position(), towerStand, top, altarStand);
               return route == null ? null : new Zipline.Plan(route, towerStand, altarStand, crystal.position(), top);
            } else {
               return null;
            }
         }
      }
   }

   public static Zipline.@Nullable Route route(float[] chain, Vec3 axis, Vec3 towerStand, Vec3 anchorTop, Vec3 altarStand) {
      int n = chain.length / 3;
      double clear = horizontal(towerStand, axis.x, axis.z) + 3.0;
      int first = -1;
      int last = -1;

      for (int i = 0; i < n; i++) {
         Vec3 p = new Vec3(chain[i * 3], chain[i * 3 + 1], chain[i * 3 + 2]);
         if (first < 0 && horizontal(p, axis.x, axis.z) >= clear) {
            first = i;
         }

         if (horizontal(p, anchorTop.x, anchorTop.z) >= 3.0) {
            last = i;
         }
      }

      if (first >= 0 && last > first) {
         List<Vec3> points = new ArrayList<>();
         Vec3 start = towerStand.add(0.0, 2.0, 0.0);
         Vec3 end = altarStand.add(0.0, 2.0, 0.0);
         Vec3 a = new Vec3(chain[first * 3], chain[first * 3 + 1], chain[first * 3 + 2]);
         Vec3 b = new Vec3(chain[last * 3], chain[last * 3 + 1], chain[last * 3 + 2]);
         arc(points, start, a, 2.0);

         for (int i = first; i <= last; i++) {
            points.add(new Vec3(chain[i * 3], chain[i * 3 + 1], chain[i * 3 + 2]));
         }

         arc(points, b, end, 1.0);
         points.add(end);
         Vec3[] p = points.toArray(new Vec3[0]);
         double[] length = new double[p.length];

         for (int i = 1; i < p.length; i++) {
            length[i] = length[i - 1] + p[i].distanceTo(p[i - 1]);
         }

         return new Zipline.Route(p, length);
      } else {
         return null;
      }
   }

   private static void arc(List<Vec3> out, Vec3 a, Vec3 b, double lift) {
      Vec3 c = new Vec3((a.x + b.x) * 0.5, Math.max(a.y, b.y) + lift, (a.z + b.z) * 0.5);
      int steps = Math.max(2, (int)Math.ceil(a.distanceTo(b) / 1.5));

      for (int i = 0; i < steps; i++) {
         double t = (double)i / steps;
         double u = 1.0 - t;
         out.add(
            new Vec3(
               u * u * a.x + 2.0 * u * t * c.x + t * t * b.x, u * u * a.y + 2.0 * u * t * c.y + t * t * b.y, u * u * a.z + 2.0 * u * t * c.z + t * t * b.z
            )
         );
      }
   }

   private static double horizontal(Vec3 p, double x, double z) {
      return Math.sqrt((p.x - x) * (p.x - x) + (p.z - z) * (p.z - z));
   }

   static @Nullable Vec3 findStand(BlockGetter level, double ox, double oz, double dx, double dz, double min, double max, int yTop, int yBottom, boolean cage) {
      int axisX = (int)Math.floor(ox);
      int axisZ = (int)Math.floor(oz);
      MutableBlockPos pos = new MutableBlockPos();

      for (int turn = 0; turn <= 14; turn++) {
         double angle = Math.toRadians((turn + 1) / 2 * 25.0 * (turn % 2 == 0 ? 1 : -1));
         double rx = dx * Math.cos(angle) - dz * Math.sin(angle);
         double rz = dx * Math.sin(angle) + dz * Math.cos(angle);

         for (double d = min; d <= max; d += 0.5) {
            int bx = (int)Math.floor(ox + rx * d);
            int bz = (int)Math.floor(oz + rz * d);
            if (!cage || Math.abs(bx - axisX) > 2 || Math.abs(bz - axisZ) > 2) {
               for (int y = yTop; y >= yBottom; y--) {
                  if (standable(level, pos, bx, y, bz)) {
                     return new Vec3(bx + 0.5, y, bz + 0.5);
                  }
               }
            }
         }
      }

      return null;
   }

   private static boolean standable(BlockGetter level, MutableBlockPos pos, int x, int y, int z) {
      pos.set(x, y - 1, z);
      if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
         return false;
      }

      for (int k = 0; k < 2; k++) {
         pos.set(x, y + k, z);
         if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
            return false;
         }
      }

      return true;
   }

   public static void tryStart(ServerPlayer player, int crystalId) {
      if (player.level() instanceof ServerLevel level
         && com.bich.shenron.reborn.BetterEnderDragon.active(level) && enabled(level)
         && player.isAlive()
         && !player.isSpectator()
         && !player.isPassenger()
         && !player.isSleeping()) {
         if (level.getEntity(crystalId) instanceof EndCrystal crystal && crystal.isAlive() && IslandChains.isTowerCrystal(level, crystal)) {
            Zipline.Plan plan = plan(level, crystal);
            if (plan != null) {
               int from = plan.startFrom(player.position());
               if (from != 0) {
                  ZiplineHandle handle = new ZiplineHandle(level, plan, from, crystal);
                  if (level.addFreshEntity(handle)) {
                     if (!player.startRiding(handle, true)) {
                        handle.discard();
                     } else {
                        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F);
                     }
                  }
               }
            }
         }
      }
   }

   public static double[] closest(Vec3 eye, Vec3 look, Vec3 a, Vec3 b) {
      Vec3 d2 = b.subtract(a);
      Vec3 r = eye.subtract(a);
      double aa = look.dot(look);
      double ee = d2.dot(d2);
      double f = d2.dot(r);
      double c = look.dot(r);
      double bb = look.dot(d2);
      double denom = aa * ee - bb * bb;
      double s = denom > 1.0E-9 ? clamp((bb * f - c * ee) / denom) : 0.0;
      double t = ee > 1.0E-9 ? (bb * s + f) / ee : 0.0;
      if (t < 0.0) {
         t = 0.0;
         s = aa > 1.0E-9 ? clamp(-c / aa) : 0.0;
      } else if (t > 1.0) {
         t = 1.0;
         s = aa > 1.0E-9 ? clamp((bb - c) / aa) : 0.0;
      }

      Vec3 p = eye.add(look.scale(s));
      Vec3 q = a.add(d2.scale(t));
      return new double[]{p.distanceTo(q), s};
   }

   private static double clamp(double v) {
      return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
   }

   public static void onDamage(LivingIncomingDamageEvent event) {
      if (event.getEntity().getVehicle() instanceof ZiplineHandle && event.getSource().is(DamageTypes.IN_WALL)) {
         event.setCanceled(true);
      }
   }

   public static String selfTest() {
      Vec3 axis = new Vec3(60.5, 94.0, 0.5);
      Vec3 top = new Vec3(7.5, 65.0, 0.5);
      float[] chain = IslandChains.curve(axis.add(0.0, 1.0, 0.0), top);
      Vec3 towerStand = new Vec3(56.5, 93.0, 0.5);
      Vec3 altarStand = new Vec3(8.5, 64.0, 0.5);
      Zipline.Route route = route(chain, axis, towerStand, top, altarStand);
      if (route == null) {
         return "zipline: no route";
      }

      Vec3[] p = route.points();
      double longest = 0.0;

      for (int i = 1; i < p.length; i++) {
         longest = Math.max(longest, p[i].distanceTo(p[i - 1]));
      }

      boolean ends = route.at(0.0).distanceTo(towerStand.add(0.0, 2.0, 0.0)) < 1.0E-6 && route.at(1.0E9).distanceTo(altarStand.add(0.0, 2.0, 0.0)) < 1.0E-6;
      double[] hit = closest(new Vec3(30.0, 80.0, -3.0), new Vec3(0.0, 0.0, 5.0), new Vec3(30.0, 79.0, 0.0), new Vec3(32.0, 80.0, 0.0));
      double[] miss = closest(new Vec3(30.0, 90.0, -3.0), new Vec3(0.0, 0.0, 5.0), new Vec3(30.0, 79.0, 0.0), new Vec3(32.0, 80.0, 0.0));
      return "zipline: points="
         + p.length
         + ", length="
         + String.format("%.1f", route.total())
         + ", ride="
         + String.format("%.1f", route.total() / 0.6 / 20.0)
         + " s, ends ok="
         + ends
         + ", longest step="
         + String.format("%.2f", longest)
         + ", aim hit/miss="
         + String.format("%.2f", hit[0])
         + "/"
         + String.format("%.2f", miss[0]);
   }

   public record Plan(Zipline.Route route, Vec3 towerStand, Vec3 altarStand, Vec3 towerAxis, Vec3 anchorTop) {
      public int startFrom(Vec3 player) {
         double hx = player.x - this.towerAxis.x;
         double hz = player.z - this.towerAxis.z;
         if (hx * hx + hz * hz <= 81.0 && player.y >= this.towerStand.y - 3.0 && player.y <= this.towerStand.y + 6.0) {
            return 1;
         } else {
            return player.distanceTo(this.anchorTop) <= 6.0 ? -1 : 0;
         }
      }
   }

   public record Route(Vec3[] points, double[] length) {
      public double total() {
         return this.length[this.length.length - 1];
      }

      public Vec3 at(double s) {
         if (s <= 0.0) {
            return this.points[0];
         }

         int n = this.points.length;
         if (s >= this.total()) {
            return this.points[n - 1];
         }

         int i = 1;

         while (i < n - 1 && this.length[i] < s) {
            i++;
         }

         double span = this.length[i] - this.length[i - 1];
         double f = span < 1.0E-9 ? 0.0 : (s - this.length[i - 1]) / span;
         return this.points[i - 1].lerp(this.points[i], f);
      }
   }
}
