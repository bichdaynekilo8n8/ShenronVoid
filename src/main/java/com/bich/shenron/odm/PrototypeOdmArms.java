package com.bich.shenron.odm;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PrototypeOdmArms {
   private static final Map<UUID, PrototypeOdmArms.ArmAim[]> aims = new HashMap<>();
   private static final Map<UUID, PrototypeOdmArms.ArmPose> leftPose = new HashMap<>();
   private static final Map<UUID, PrototypeOdmArms.ArmPose> rightPose = new HashMap<>();

   static void clear() { aims.clear(); leftPose.clear(); rightPose.clear(); }

   private PrototypeOdmArms() {
   }

   public static boolean poseArms(PlayerModel<?> model, AbstractClientPlayer player) {
      if (!OdmHarness.getGear(player).is(OdmItems.TRAINING_RIG.get())) {
         return false;
      }

      float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
      aimArm(model, player, true, partialTick);
      aimArm(model, player, false, partialTick);
      model.leftSleeve.copyFrom(model.leftArm);
      model.rightSleeve.copyFrom(model.rightArm);
      long frame = System.nanoTime();
      leftPose.put(player.getUUID(), record(model.leftArm, frame));
      rightPose.put(player.getUUID(), record(model.rightArm, frame));
      return true;
   }

   public static void poseApgArms(PlayerModel<?> model, AbstractClientPlayer player) {
      boolean mainIsRight = player.getMainArm() == HumanoidArm.RIGHT;
      boolean mainIsApg = player.getMainHandItem().getItem() == OdmItems.APG_GUN.get();
      boolean offIsApg = player.getOffhandItem().getItem() == OdmItems.APG_GUN.get();
      boolean rightHasGun = mainIsRight ? mainIsApg : offIsApg;
      boolean leftHasGun = mainIsRight ? offIsApg : mainIsApg;
      float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
      aimArm(model, player, true, partialTick, leftHasGun);
      aimArm(model, player, false, partialTick, rightHasGun);
      model.leftSleeve.copyFrom(model.leftArm);
      model.rightSleeve.copyFrom(model.rightArm);
      long frame = System.nanoTime();
      leftPose.put(player.getUUID(), record(model.leftArm, frame));
      rightPose.put(player.getUUID(), record(model.rightArm, frame));
   }

   public static boolean holdsApgGun(Player player, boolean left) {
      boolean mainIsLeft = player.getMainArm() == HumanoidArm.LEFT;
      return (left == mainIsLeft ? player.getMainHandItem() : player.getOffhandItem()).getItem() == OdmItems.APG_GUN.get();
   }

   private static void aimArm(PlayerModel<?> model, AbstractClientPlayer player, boolean left, float partialTick) {
      aimArm(model, player, left, partialTick, true);
   }

   private static void aimArm(PlayerModel<?> model, AbstractClientPlayer player, boolean left, float partialTick, boolean allowed) {
      PrototypeOdmArms.ArmAim aim = aims.computeIfAbsent(
         player.getUUID(), k -> new PrototypeOdmArms.ArmAim[]{new PrototypeOdmArms.ArmAim(), new PrototypeOdmArms.ArmAim()}
      )[left ? 0 : 1];
      long nowNs = System.nanoTime();
      float dtTicks = aim.lastNs == 0L ? 0.0F : Math.min((float)(nowNs - aim.lastNs) / 5.0E7F, 5.0F);
      aim.lastNs = nowNs;
      Vec3 hook = allowed ? firedHook(player, left) : null;
      boolean wantAim = hook != null;
      if (hook != null) {
         aim.hook = hook;
      }

      float step = dtTicks / (wantAim ? 3 : 5);
      aim.weight = wantAim ? Math.min(1.0F, aim.weight + step) : Math.max(0.0F, aim.weight - step);
      if (!(aim.weight <= 0.0F) && aim.hook != null) {
         float weight = 0.5F - 0.5F * Mth.cos(aim.weight * Mth.PI);
         ModelPart arm = left ? model.leftArm : model.rightArm;
         Vec3 shoulder = toWorld(player, partialTick, new Vector3f(arm.x, arm.y, arm.z).div(16.0F));
         Vec3 toHook = aim.hook.subtract(shoulder);
         if (!(toHook.lengthSqr() < 1.0E-6)) {
            Vector3f d = toModel(player, partialTick, toHook.normalize());
            float xRot = -((float)Math.acos(Mth.clamp(d.y, -1.0F, 1.0F)));
            float yRot = (float)Math.atan2(-d.x, -d.z);
            Vector3f rotation = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot)
                  .slerp(new Quaternionf().rotationZYX(0, yRot, xRot), weight).getEulerAnglesZYX(new Vector3f());
            arm.xRot = rotation.x;
            arm.yRot = rotation.y;
            arm.zRot = rotation.z;
         }
      }
   }

   public static Vec3 gripPosition(AbstractClientPlayer player, boolean left, Vec3 hookEnd, float partialTick) {
      PrototypeOdmArms.ArmPose pose = (left ? leftPose : rightPose).get(player.getUUID());
      if (pose != null && System.nanoTime() - pose.frame() < 100000000L) {
         Vector3f hand = new Quaternionf()
            .rotationZYX(pose.zRot(), pose.yRot(), pose.xRot())
            .transform(new Vector3f(0.0F, 10.5F, 0.0F))
            .add(pose.x(), pose.y(), pose.z())
            .div(16.0F);
         return toWorld(player, partialTick, hand);
      } else {
         Vec3 shoulder = toWorld(player, partialTick, new Vector3f(left ? 5.0F : -5.0F, 2.0F, 0.0F).div(16.0F));
         Vec3 dir = hookEnd.subtract(shoulder);
         return dir.lengthSqr() < 1.0E-6 ? shoulder : shoulder.add(dir.normalize().scale(0.6152344F));
      }
   }

   private static Vec3 firedHook(AbstractClientPlayer player, boolean left) {
      if (player == Minecraft.getInstance().player) {
         HookPoint h = left ? ODMTickHandler.getLeftHook() : ODMTickHandler.getRightHook();
         return h != null && !h.isRetracting ? h.getCurrentPosition() : null;
      } else {
         RemoteHookTracker.RemoteHookData d = RemoteHookTracker.getHookData(player.getId());
         if (d == null) {
            return null;
         } else if (left) {
            return d.leftActive && !d.leftRetracting ? d.getLeftCurrentPosition() : null;
         } else {
            return d.rightActive && !d.rightRetracting ? d.getRightCurrentPosition() : null;
         }
      }
   }

   private static Vec3 toWorld(AbstractClientPlayer player, float partialTick, Vector3f modelPoint) {
      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
      Vector3f v = new Vector3f(-modelPoint.x, -(modelPoint.y - 1.501F), modelPoint.z).mul(0.9375F);
      new Quaternionf().rotationY((180.0F - bodyYaw) * (float) (Math.PI / 180.0)).transform(v);
      Quaternionf body = bodyRotation(player, partialTick, bodyYaw);
      if (body != null) {
         float pivot = rotationPivot(player);
         v.sub(0.0F, pivot, 0.0F);
         body.transform(v);
         v.add(0.0F, pivot, 0.0F);
      }

      return player.getPosition(partialTick).add(v.x, v.y, v.z);
   }

   private static Vector3f toModel(AbstractClientPlayer player, float partialTick, Vec3 worldDir) {
      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
      Vector3f v = new Vector3f((float)worldDir.x, (float)worldDir.y, (float)worldDir.z);
      Quaternionf body = bodyRotation(player, partialTick, bodyYaw);
      if (body != null) {
         body.conjugate().transform(v);
      }

      new Quaternionf().rotationY(-(180.0F - bodyYaw) * (float) (Math.PI / 180.0)).transform(v);
      return v.set(-v.x, -v.y, v.z).normalize();
   }

   static Quaternionf bodyRotation(AbstractClientPlayer player, float partialTick, float bodyYaw) {
      Quaternionf rot = ODMReleaseSpinHandler.getRenderRotation(player.getUUID(), partialTick, new Quaternionf());
      Quaternionf tilt = ODMUpOrbitTilt.getRenderRotation(player.getUUID(), partialTick);
      if (tilt != null) {
         rot = rot == null ? tilt : tilt.mul(rot);
      }

      Quaternionf torpedo = ODMTorpedoTilt.getRenderRotation(player.getUUID(), partialTick, bodyYaw);
      if (torpedo != null) {
         rot = rot == null ? torpedo : torpedo.mul(rot);
      }

      return rot;
   }

   static float rotationPivot(AbstractClientPlayer player) {
      float height = TorpedoHitbox.isSmall(player) ? 1.8F : player.getBbHeight();
      return height * 0.5F;
   }

   private static PrototypeOdmArms.ArmPose record(ModelPart arm, long frame) {
      return new PrototypeOdmArms.ArmPose(arm.x, arm.y, arm.z, arm.xRot, arm.yRot, arm.zRot, frame);
   }

   private static final class ArmAim {
      float weight;
      Vec3 hook;
      long lastNs;
   }

   private record ArmPose(float x, float y, float z, float xRot, float yRot, float zRot, long frame) {
   }
}
