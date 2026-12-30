package com.bich.shenron.odm;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ODMReleaseSpinHandler {
   public static boolean ENABLED = true;
   public static boolean APG_ENABLED = true;
   private static final Vector3f WORLD_UP = new Vector3f(0.0F, 1.0F, 0.0F);
   private static final Map<UUID, ODMReleaseSpinHandler.SpinState> states = new HashMap<>();

   private ODMReleaseSpinHandler() {
   }

   static void clear() { states.clear(); }


   static void tick(Minecraft mc) {
      if (mc.level != null && !mc.isPaused()) {
         states.keySet().removeIf(uuid -> mc.level.getPlayerByUUID(uuid) == null);

         for (AbstractClientPlayer player : mc.level.players()) {
            tickPlayer(mc, player);
         }
      } else {
         if (mc.level == null) {
            states.clear();
         }
      }
   }

   private static void tickPlayer(Minecraft mc, AbstractClientPlayer player) {
      boolean wearing = OdmItems.isODMGear(OdmHarness.getGear(player).getItem());
      boolean advanced = ODMNetworking.advancedProfile();
      ODMReleaseSpinHandler.SpinState s = states.get(player.getUUID());
      if (ENABLED && wearing && !player.isPassenger()) {
         if (s == null) {
            s = new ODMReleaseSpinHandler.SpinState();
            states.put(player.getUUID(), s);
         }

         s.prevRot.set(s.rot);
         Vec3 left = null;
         Vec3 right = null;
         boolean isLocal = mc.player != null && player.getUUID().equals(mc.player.getUUID());
         if (isLocal) {
            HookPoint l = ODMTickHandler.getLeftHook();
            HookPoint r = ODMTickHandler.getRightHook();
            if (l != null && !l.isExtending && !l.isRetracting) {
               left = advanced ? l.geometry(player.level().getGameTime()).end() : l.anchor();
            }

            if (r != null && !r.isExtending && !r.isRetracting) {
               right = advanced ? r.geometry(player.level().getGameTime()).end() : r.anchor();
            }
         } else {
            RemoteHookTracker.RemoteHookData d = RemoteHookTracker.getHookData(player.getId());
            if (d != null) {
               if (d.leftActive && !d.leftExtending && !d.leftRetracting) {
               left = advanced ? d.left.geometry(player.level().getGameTime()).end() : d.leftPosition;
               }

               if (d.rightActive && !d.rightExtending && !d.rightRetracting) {
               right = advanced ? d.right.geometry(player.level().getGameTime()).end() : d.rightPosition;
               }
            }
         }

         boolean latched = left != null || right != null;
         boolean aiming = !player.onGround() && isAimingApg(player, isLocal);
         Vec3 vel = new Vec3(
            player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo
         );
         Vec3 center = player.position().add(0.0, advanced ? .64 : player.getBbHeight() * .5, 0.0);
         if (latched) {
            Vec3 sum = Vec3.ZERO;
            int n = 0;
            if (left != null) {
               sum = sum.add(ropeOmega(center, left, vel));
               n++;
            }

            if (right != null) {
               sum = sum.add(ropeOmega(center, right, vel));
               n++;
            }

            s.ropeOmega = sum.scale(1.0 / n);
            if (s.spinning && s.settleTicks == 0 && !aiming) {
               beginSettle(s, 6);
            }
         } else if (s.wasLatched && !player.onGround()) {
            startSpin(s, player, vel);
         }

         s.wasLatched = latched;
         if (s.spinning && s.settleTicks == 0 && player.onGround()) {
            beginSettle(s, 4);
         }

         if (aiming) {
            s.spinning = true;
            s.settleTicks = 0;
            s.aimHold = true;
            Vector3f err = rotationError(aimTarget(s, player), s.rot);
            s.omega.mul(0.88F).add(err.mul(0.02F));
            integrateSpin(s);
         } else {
            if (s.aimHold) {
               s.aimHold = false;
               if (s.spinning && s.settleTicks == 0 && s.omega.length() < 0.089999996F) {
                  beginSettle(s, 16);
               }
            }

            if (s.settleTicks > 0) {
               s.settleTicks--;
               float t = 1.0F - (float)s.settleTicks / s.settleTotal;
               t = t * t * (3.0F - 2.0F * t);
               new Quaternionf(s.settleFrom).slerp(new Quaternionf(), t, s.rot);
               if (s.settleTicks == 0) {
                  s.rot.identity();
                  s.prevRot.identity();
                  s.spinning = false;
               }
            } else if (s.spinning) {
               integrateSpin(s);
               s.omega.mul(0.99F);
            }
         }
      } else {
         if (s != null) {
            states.remove(player.getUUID());
         }
      }
   }

   private static void integrateSpin(ODMReleaseSpinHandler.SpinState s) {
      float angle = s.omega.length();
      if (angle > 1.0E-5F) {
         Quaternionf step = new Quaternionf().fromAxisAngleRad(s.omega.x / angle, s.omega.y / angle, s.omega.z / angle, angle);
         step.mul(s.rot, s.rot);
         s.rot.normalize();
      }
   }

   private static Vector3f rotationError(Quaternionf to, Quaternionf from) {
      Quaternionf d = new Quaternionf(to).mul(new Quaternionf(from).conjugate());
      if (d.w < 0.0F) {
         d.set(-d.x, -d.y, -d.z, -d.w);
      }

      float sinHalf = (float)Math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z);
      if (sinHalf < 1.0E-6F) {
         return new Vector3f(d.x, d.y, d.z).mul(2.0F);
      }

      float angle = 2.0F * (float)Math.atan2(sinHalf, d.w);
      return new Vector3f(d.x, d.y, d.z).mul(angle / sinHalf);
   }

   private static Vec3 ropeOmega(Vec3 center, Vec3 hook, Vec3 vel) {
      Vec3 r = center.subtract(hook);
      double r2 = r.lengthSqr();
      return r2 < 1.0 ? Vec3.ZERO : r.cross(vel).scale(1.0 / r2);
   }

   private static Vector3f facing(float yawDeg) {
      float yawRad = yawDeg * (float) (Math.PI / 180.0);
      return new Vector3f(-Mth.sin(yawRad), 0.0F, Mth.cos(yawRad));
   }

   private static void startSpin(ODMReleaseSpinHandler.SpinState s, AbstractClientPlayer player, Vec3 vel) {
      Vector3f axis = facing(player.yBodyRot).cross(WORLD_UP);
      Vec3 w = s.ropeOmega.add(new Vec3(axis.x, axis.y, axis.z).scale(vel.y * 0.25));
      if (ODMAnimationHandler.ticksSinceTorpedo(player) > 40L) {
         double mag = w.length();
         if (!(mag < 0.03F)) {
            if (mag > 0.6F) {
               w = w.scale(0.6F / mag);
            }

            s.omega.set((float)w.x, (float)w.y, (float)w.z);
            s.spinning = true;
            s.settleTicks = 0;
         }
      }
   }

   private static void beginSettle(ODMReleaseSpinHandler.SpinState s, int ticks) {
      s.settleFrom.set(s.rot);
      s.settleTicks = ticks;
      s.settleTotal = ticks;
      s.omega.zero();
   }

   private static boolean isApgReady(AbstractClientPlayer player) {
      if (!APG_ENABLED) {
         return false;
      } else {
         return OdmHarness.getGear(player).getItem() != OdmItems.ODM_APG.get()
            ? false
            : player.getMainHandItem().getItem() == OdmItems.APG_GUN.get() || player.getOffhandItem().getItem() == OdmItems.APG_GUN.get();
      }
   }

   private static boolean isAimingApg(AbstractClientPlayer player, boolean isLocal) {
      if (!isApgReady(player)) {
         return false;
      } else {
         return !isLocal
            ? player.isUsingItem()
            : ODMClient.aiming();
      }
   }

   private static Quaternionf aimTarget(ODMReleaseSpinHandler.SpinState s, AbstractClientPlayer player) {
      Vector3f fwd0 = facing(player.yBodyRot);
      Vector3f up0 = new Vector3f(WORLD_UP);
      Vector3f right0 = new Vector3f(fwd0).cross(up0);
      Vec3 view = player.getViewVector(1.0F);
      Vector3f fwd = new Vector3f((float)view.x, (float)view.y, (float)view.z).normalize();
      Vector3f curUp = s.rot.transform(new Vector3f(up0));
      Vector3f up = new Vector3f(curUp).sub(new Vector3f(fwd).mul(curUp.dot(fwd)));
      if (up.lengthSquared() < 1.0E-4F) {
         Vector3f curFwd = s.rot.transform(new Vector3f(fwd0));
         up.set(curFwd).negate().sub(new Vector3f(fwd).mul(-curFwd.dot(fwd)));
         if (up.lengthSquared() < 1.0E-4F) {
            up.set(WORLD_UP);
         }
      }

      up.normalize();
      Vector3f right = new Vector3f(fwd).cross(up);
      Matrix3f target = new Matrix3f(right, up, fwd);
      Matrix3f canon = new Matrix3f(right0, up0, fwd0).transpose();
      return new Quaternionf().setFromNormalized(target.mul(canon)).normalize();
   }

   public static void applyRecoil(int entityId, int handMask) {
      Minecraft mc = Minecraft.getInstance();
      if (ENABLED && mc.level != null) {
         if (mc.level.getEntity(entityId) instanceof AbstractClientPlayer player) {
            if (!player.onGround() && isApgReady(player)) {
               ODMReleaseSpinHandler.SpinState s = states.get(player.getUUID());
               if (s != null) {
                  Vector3f bodyFwd = s.rot.transform(facing(player.yBodyRot));
                  Vector3f bodyUp = s.rot.transform(new Vector3f(WORLD_UP));
                  boolean dual = Integer.bitCount(handMask) >= 2;
                  Vector3f kick = new Vector3f(bodyFwd).cross(bodyUp).normalize().mul(dual ? 1.0F : 0.35F);
                  if (!dual) {
                     boolean mainFired = (handMask & 1) != 0;
                     boolean rightFired = mainFired == (player.getMainArm() == HumanoidArm.RIGHT);
                     kick.add(new Vector3f(bodyUp).mul(rightFired ? -0.12F : 0.12F));
                  }

                  s.omega.add(kick);
                  s.spinning = true;
                  s.settleTicks = 0;
               }
            }
         }
      }
   }

   public static float[] getBodyRelativeAim(AbstractClientPlayer player, float partialTick) {
      Quaternionf rot = getRenderRotation(player.getUUID(), partialTick, new Quaternionf());
      if (rot == null) {
         return null;
      }

      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
      Vec3 view = player.getViewVector(partialTick);
      Vector3f local = rot.conjugate().transform(new Vector3f((float)view.x, (float)view.y, (float)view.z));
      float f = local.dot(facing(bodyYaw));
      float r = local.dot(facing(bodyYaw + 90.0F));
      float pitch = (float)(-Math.asin(Mth.clamp(local.y, -1.0F, 1.0F)));
      float yaw = (float)Math.atan2(r, f);
      float limit = (float) (Math.PI * 4.0 / 9.0);
      return new float[]{Mth.clamp(pitch, -limit, limit), Mth.clamp(yaw, -limit, limit)};
   }

   public static Quaternionf getRenderRotation(UUID uuid, float partialTick, Quaternionf out) {
      ODMReleaseSpinHandler.SpinState s = states.get(uuid);
      return s != null && s.spinning ? new Quaternionf(s.prevRot).slerp(s.rot, partialTick, out) : null;
   }

   private static final class SpinState {
      boolean wasLatched;
      Vec3 ropeOmega = Vec3.ZERO;
      Vector3f omega = new Vector3f();
      final Quaternionf rot = new Quaternionf();
      final Quaternionf prevRot = new Quaternionf();
      boolean spinning;
      int settleTicks;
      int settleTotal;
      final Quaternionf settleFrom = new Quaternionf();
      boolean aimHold;
   }
}
