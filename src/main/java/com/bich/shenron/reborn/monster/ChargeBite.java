package com.bich.shenron.reborn.monster;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One server-side jaw strike per charge. Times follow attack_charge's jaw keyframes. */
final class ChargeBite {
   static final int IMPACT = 19;
   static final int DURATION = 24;
   private static final double RANGE = 4.0;
   private long start = -1L;
   private boolean charging;
   private boolean spent;
   private Vec3 previousHead = Vec3.ZERO;

   void reset() {
      start = -1L;
      previousHead = Vec3.ZERO;
      charging = false;
      spent = false;
   }

   boolean beginTick(long now, boolean inCharge, boolean holding, Vec3 head) {
      // A short vanilla charge can return to holding before the jaw closes.
      if (!inCharge && !holding) {
         reset();
         return false;
      }
      boolean begin = inCharge && !charging;
      charging = inCharge;
      if (begin) {
         start = now;
         spent = false;
      }
      previousHead = head;
      return begin;
   }

   boolean active(long now) {
      return start >= 0L && now >= start && now - start < DURATION;
   }

   boolean consume(long now) {
      if (spent || !active(now) || now - start < IMPACT) return false;
      spent = true;
      return true;
   }

   boolean hits(Vec3 head, AABB body) {
      if (body.distanceToSqr(head) <= RANGE * RANGE) return true;
      if (previousHead.distanceToSqr(head) > 16 * 16) return false;
      if (body.distanceToSqr(previousHead) <= RANGE * RANGE) return true;
      AABB bounds = body.inflate(RANGE);
      if (!bounds.contains(previousHead) && !bounds.contains(head) && bounds.clip(previousHead, head).isEmpty()) return false;

      // Squared distance to the box is convex along the segment. Test the swept
      // sphere, excluding the inflated box's corners, only on possible crossings.
      double lo = 0, hi = 1;
      for (int i = 0; i < 20; i++) {
         double a = (2 * lo + hi) / 3, b = (lo + 2 * hi) / 3;
         double da = body.distanceToSqr(previousHead.lerp(head, a));
         double db = body.distanceToSqr(previousHead.lerp(head, b));
         if (Math.min(da, db) <= RANGE * RANGE) return true;
         if (da < db) hi = b;
         else lo = a;
      }
      return false;
   }
}
