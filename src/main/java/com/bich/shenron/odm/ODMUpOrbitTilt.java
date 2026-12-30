package com.bich.shenron.odm;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ODMUpOrbitTilt {
   private static final Map<UUID, ODMUpOrbitTilt.TiltState> states = new HashMap<>();

   private ODMUpOrbitTilt() {
   }

   static void clear() { states.clear(); }


   static void tick(Minecraft mc) {
      if (mc.level == null) {
         states.clear();
      } else if (!mc.isPaused()) {
         states.keySet().removeIf(uuid -> mc.level.getPlayerByUUID(uuid) == null);

         for (AbstractClientPlayer player : mc.level.players()) {
            tickPlayer(mc, player);
         }
      }
   }

   private static void tickPlayer(Minecraft mc, AbstractClientPlayer player) {
      boolean isLocal = mc.player != null && player.getUUID().equals(mc.player.getUUID());
      if (ODMNetworking.advancedProfile()) {
         advancedTilt(player, isLocal);
         return;
      }
      Vec3 left = null;
      Vec3 right = null;
      boolean ropeTilt;
      boolean orbitingSideways;
      if (isLocal) {
         ropeTilt = ODMTickHandler.isLocalRopeTilting();
         orbitingSideways = ODMTickHandler.getLocalOrbitDir() != 0;
         HookPoint l = ODMTickHandler.getLeftHook();
         HookPoint r = ODMTickHandler.getRightHook();
         if (l != null && !l.isExtending && !l.isRetracting) {
            left = l.anchor();
         }

         if (r != null && !r.isExtending && !r.isRetracting) {
            right = r.anchor();
         }
      } else {
         RemoteHookTracker.RemoteHookData d = RemoteHookTracker.getHookData(player.getId());
         ropeTilt = d != null && d.ropeTilt;
         orbitingSideways = d != null && d.orbitDir != 0;
         if (d != null) {
            if (d.leftActive && !d.leftExtending && !d.leftRetracting) {
               left = d.leftPosition;
            }

            if (d.rightActive && !d.rightExtending && !d.rightRetracting) {
               right = d.rightPosition;
            }
         }
      }

      Vec3 hook = left != null && right != null ? left.add(right).scale(0.5) : (left != null ? left : right);
      boolean tiltingGear = RealisticODM.isEnabled() || OdmHarness.getGear(player).is(OdmItems.TRAINING_RIG.get());
      boolean active = tiltingGear && ropeTilt && hook != null && !player.onGround() && !ODMAnimationHandler.isPerching(player.getUUID());
      if (active) {
         player.yBodyRot = Mth.rotLerp(0.25F, player.yBodyRotO, player.yHeadRot);
      }

      ODMUpOrbitTilt.TiltState s = states.get(player.getUUID());
      if (s == null) {
         if (!active) {
            return;
         }

         s = new ODMUpOrbitTilt.TiltState();
         states.put(player.getUUID(), s);
      }

      s.prevAmount = s.amount;
      s.side = s.side + ((orbitingSideways ? 1.0F : 0.0F) - s.side) * 0.15F;
      if (hook != null) {
         Vec3 centre = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
         Vec3 toHook = hook.subtract(centre);
         if (toHook.lengthSqr() > 1.0E-4) {
            Vector3f target = new Vector3f((float)toHook.x, (float)toHook.y, (float)toHook.z).normalize();
            if (s.amount < 0.01F) {
               s.rope.set(target);
            } else {
               s.rope.lerp(target, 0.3F).normalize();
            }
         }

         Vector3f axis = new Vector3f(0.0F, 1.0F, 0.0F).cross(s.rope);
         if (axis.lengthSquared() > 1.0E-4F) {
            s.lastAxis.set(axis).normalize();
         }
      }

      float target = active ? 1.0F : 0.0F;
      s.amount = s.amount + (target - s.amount) * 0.15F;
      s.previousRotation.set(s.rotation);
      s.rotation.set(ropeRotation(s));
      if (!active && s.amount < 0.01F && s.prevAmount < 0.01F) {
         states.remove(player.getUUID());
      }
   }

   private static void advancedTilt(AbstractClientPlayer player, boolean local) {
      var remote = RemoteHookTracker.getHookData(player.getId());
      boolean active = !player.onGround() && (local ? ODMClient.isFlying() : remote != null && remote.flying);
      TiltState state = states.get(player.getUUID());
      if (state == null && !active) return;
      if (state == null) {
         state = new TiltState();
         states.put(player.getUUID(), state);
      }
      var prediction = ODMAdvancedPrediction.state();
      Vec3 thrust = active ? local ? prediction.thrust() : remote.thrust : Vec3.ZERO;
      float left = active ? local ? tension(prediction.left()) : tension(remote.left) : 0;
      float right = active ? local ? tension(prediction.right()) : tension(remote.right) : 0;
      Vec3 forward = Vec3.directionFromRotation(0, player.yBodyRot);
      Vec3 side = Vec3.directionFromRotation(0, player.yBodyRot + 90);
      Vec3 motion = player.position().subtract(player.xo, player.yo, player.zo);
      float pitch = active ? (float) Math.clamp(motion.dot(forward) * .11 + thrust.dot(forward) * .65, -.27, .36) : 0;
      float roll = active ? (float) Math.clamp((left - right) * .65 + thrust.dot(side) * 1.8, -.36, .36) : 0;
      var target = new Quaternionf().fromAxisAngleRad(side.toVector3f(), pitch)
              .mul(new Quaternionf().fromAxisAngleRad(forward.toVector3f(), roll));
      state.previousRotation.set(state.rotation);
      state.rotation.slerp(target, .26F);
      if (!active && Math.abs(state.rotation.w) > .9999F) states.remove(player.getUUID());
   }

   private static float tension(ODMAdvancedPhysics.Rope rope) { return rope == null ? 0 : (float) rope.tension(); }
   private static float tension(HookPoint rope) { return rope == null ? 0 : rope.tension(); }

   public static Quaternionf getRenderRotation(UUID uuid, float partialTick) {
      ODMUpOrbitTilt.TiltState s = states.get(uuid);
      if (s == null) {
         return null;
      }

      return new Quaternionf(s.previousRotation).slerp(s.rotation, partialTick);
   }

   private static Quaternionf ropeRotation(TiltState s) {
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f rope = s.rope;
      if (rope.lengthSquared() < 1.0E-6F) {
         return new Quaternionf();
      }

      float full = (float)Math.acos(Mth.clamp(up.dot(rope), -1.0F, 1.0F));
      float over = Mth.clamp((0.2F - rope.y) / 0.4F, 0.0F, 1.0F);
      over = over * over * (3.0F - 2.0F * over);
      float fraction = Mth.lerp(over, 0.75F, 1.0F);
      float cap = Mth.lerp(over, 70.0F, 180.0F) * (float) (Math.PI / 180.0);
      float side = s.side;
      if (side > 0.001F) {
         fraction = Mth.lerp(side, fraction, 0.45F);
         cap = Mth.lerp(side, cap, 0.61086524F);
      }

      float angle = Math.min(full * fraction, cap) * s.amount;
      if (angle < 1.0E-4F) {
         return new Quaternionf();
      }

      Vector3f axis = new Vector3f(up).cross(rope);
      if (axis.lengthSquared() < 1.0E-4F) {
         axis.set(s.lastAxis);
      }

      axis.normalize();
      return new Quaternionf().fromAxisAngleRad(axis.x, axis.y, axis.z, angle);
   }

   private static final class TiltState {
      float amount;
      float prevAmount;
      float side;
      Vector3f rope = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f lastAxis = new Vector3f(1.0F, 0.0F, 0.0F);
      final Quaternionf previousRotation = new Quaternionf();
      final Quaternionf rotation = new Quaternionf();
   }
}
