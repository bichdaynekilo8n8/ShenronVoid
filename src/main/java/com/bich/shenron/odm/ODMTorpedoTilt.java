package com.bich.shenron.odm;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ODMTorpedoTilt {
   private static final Map<UUID, ODMTorpedoTilt.TiltState> states = new HashMap<>();
   private static boolean localSmall = false;

   private ODMTorpedoTilt() {
   }

   static void clear() { states.clear(); localSmall = false; }


   static void tick(Minecraft mc) {
      if (mc.level == null) {
         states.clear();
         localSmall = false;
         TorpedoHitbox.clearClient();
      } else if (!mc.isPaused()) {
         tickLocalHitbox(mc);
         states.keySet().removeIf(uuid -> mc.level.getPlayerByUUID(uuid) == null);

         for (AbstractClientPlayer player : mc.level.players()) {
            tickPlayer(player);
         }
      }
   }

   private static void tickLocalHitbox(Minecraft mc) {
      if (mc.player != null) {
         boolean want = ODMAnimationHandler.isTorpedoing(mc.player.getUUID()) && !mc.player.onGround();
         if (want != localSmall) {
            localSmall = want;
            TorpedoHitbox.set(mc.player, want);
         }
      }
   }

   private static void tickPlayer(AbstractClientPlayer player) {
      boolean active = ODMAnimationHandler.isTorpedoing(player.getUUID());
      ODMTorpedoTilt.TiltState s = states.get(player.getUUID());
      if (s == null) {
         if (!active) {
            return;
         }

         s = new ODMTorpedoTilt.TiltState();
         states.put(player.getUUID(), s);
      }

      s.prevAmount = s.amount;
      s.prevDir.set(s.dir);
      double dx = player.getX() - player.xo;
      double dy = player.getY() - player.yo;
      double dz = player.getZ() - player.zo;
      double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (speed > 0.05) {
         Vector3f target = new Vector3f((float)dx, (float)dy, (float)dz).normalize();
         if (s.amount < 0.01F) {
            s.dir.set(target);
         } else {
            s.dir.lerp(target, 0.35F).normalize();
         }
      }

      s.amount = s.amount + ((active ? 1.0F : 0.0F) - s.amount) * 0.15F;
      if (!active && s.amount < 0.01F && s.prevAmount < 0.01F) {
         states.remove(player.getUUID());
      }
   }

   public static Quaternionf getRenderRotation(UUID uuid, float partialTick, float bodyYaw) {
      ODMTorpedoTilt.TiltState s = states.get(uuid);
      if (s == null) {
         return null;
      }

      float amount = Mth.lerp(partialTick, s.prevAmount, s.amount);
      if (amount < 0.001F) {
         return null;
      }

      float max = (float) (Math.PI * 4.0 / 9.0);
      float past = Mth.clamp((float) Math.asin(Mth.clamp(s.prevDir.y, -1, 1)), -max, max) * s.prevAmount;
      float current = Mth.clamp((float) Math.asin(Mth.clamp(s.dir.y, -1, 1)), -max, max) * s.amount;
      float yawRad = bodyYaw * (float) (Math.PI / 180.0);
      Vector3f forward = new Vector3f(-Mth.sin(yawRad), 0.0F, Mth.cos(yawRad));
      Vector3f axis = new Vector3f(forward).cross(0.0F, 1.0F, 0.0F).normalize();
      return new Quaternionf().fromAxisAngleRad(axis.x, axis.y, axis.z, past)
            .slerp(new Quaternionf().fromAxisAngleRad(axis.x, axis.y, axis.z, current), partialTick);
   }

   private static final class TiltState {
      float amount;
      float prevAmount;
      final Vector3f dir = new Vector3f(0.0F, 1.0F, 0.0F);
      final Vector3f prevDir = new Vector3f(0.0F, 1.0F, 0.0F);
   }
}
