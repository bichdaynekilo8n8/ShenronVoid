package com.bich.shenron.odm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class HookLineRenderer {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final int SEGMENTS = 30;
    private static final double WIDTH = 0.03;
    private static final RenderType CABLE = RenderType.entityCutoutNoCull(OdmItems.id("textures/entity/odm_cable.png"));
   private static final int[] HOOK_COLOR = new int[]{78, 80, 86};
   private static final Vec3 LIGHT = new Vec3(0.3, 1.0, 0.5).normalize();
   private static final double[][][] HOOK_SHAPE = new double[][][]{
      {{-0.005, -0.035}, {-0.005, 0.035}, {0.09, 0.0}, {0.09, 0.0}},
      {{-0.2, -0.014}, {-0.2, 0.014}, {-0.005, 0.014}, {-0.005, -0.014}},
      {{-0.23, -0.025}, {-0.23, 0.025}, {-0.2, 0.025}, {-0.2, -0.025}},
      {{-0.005, 0.02}, {-0.11, 0.08}, {-0.125, 0.075}, {-0.03, 0.012}},
      {{-0.005, -0.02}, {-0.11, -0.08}, {-0.125, -0.075}, {-0.03, -0.012}}
   };
   private static final double HOOK_BACK = 0.22;


    private HookLineRenderer() {}

    static Vec3 belt(AbstractClientPlayer player, boolean left, float partial) {
        float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        float side = left ? 0.30F : -0.30F;
        var offset = new Vector3f(Mth.cos(yaw * Mth.DEG_TO_RAD) * side, 0.64F, Mth.sin(yaw * Mth.DEG_TO_RAD) * side);
        var rotation = PrototypeOdmArms.bodyRotation(player, partial, yaw);
        if (rotation != null) {
            float pivot = PrototypeOdmArms.rotationPivot(player);
            rotation.transform(offset.sub(0, pivot, 0)).add(0, pivot, 0);
        }
        return player.getPosition(partial).add(new Vec3(offset));
    }

    static void renderHookLines(RenderLevelStageEvent event) {
        var game = Minecraft.getInstance();
        if (game.player == null || game.level == null) return;
        var buffers = game.renderBuffers().bufferSource();
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        long tick = game.level.getGameTime();
        for (var player : game.level.players()) {
            boolean local = player == game.player;
            if (!local && player.distanceToSqr(camera) > 96 * 96) continue;
            var data = RemoteHookTracker.getHookData(player.getId());
            if (data == null && !local) continue;
            var gear = OdmHarness.getGear(player);
            boolean apg = gear.is(OdmItems.ODM_APG.get());
            boolean rig = gear.is(OdmItems.TRAINING_RIG.get());
            if (data != null || local) {
                Vec3 bend = data == null ? Vec3.ZERO : data.previousBend.lerp(data.bend, partial);
                for (int side = 0; side < 2; side++) {
                    boolean left = side == 0;
                    var hook = data == null ? null : left ? data.left : data.right;
                    if (local) hook = ODMClient.displayHook(side, hook, tick);
                    if (hook == null) continue;
                    boolean advanced = ODMNetworking.advancedProfile();
                    boolean latched = !hook.isExtending && !hook.isRetracting;
                    Vec3 start = advanced && latched ? ODMAdvancedPhysics.attachment(player.getPosition(partial),
                            Mth.rotLerp(partial, player.yRotO, player.getYRot()), side)
                            : anchor(player, left, hook.getCurrentPosition(), partial, game, event, apg, rig);
                    var retract = hook.isRetracting ? hook.retraction(start, tick, partial) : null;
                    Vec3 end = retract == null ? hook.head(start, tick, partial) : retract.head();
                    var rope = local && advanced ? side == 0 ? ODMAdvancedPrediction.state().left()
                            : ODMAdvancedPrediction.state().right() : null;
                    boolean predicted = rope != null && rope.anchor().castId() == hook.castId();
                    var wraps = retract != null ? retract.wraps() : latched && predicted ? rope.anchor().wraps() : hook.wraps();
                    Vec3 last = wraps.isEmpty() ? start : wraps.getFirst();
                    double length = last.distanceTo(end);
                    if (length < 0.05) continue;
                    Vec3 direction = end.subtract(last).scale(1 / length);
                    float wave = hook.isExtending || hook.isRetracting ? 1 - hook.progress(tick, partial) : 0;
                    double back = Math.min(HOOK_BACK, length * 0.4);
                    int light = LevelRenderer.getLightColor(game.level, BlockPos.containing(start));
                    Vec3 cursor = start;
                    double slack = predicted ? rope.slack() : hook.slack();
                    double tension = predicted ? rope.tension() : hook.tension();
                    Vec3 sag = advanced ? new Vec3(0, -Math.min(.75, slack * .6) / (1 + tension * 5), 0) : bend;
                    for (int i = wraps.size() - 1; i >= 0; i--) {
                        Vec3 point = wraps.get(i);
                        cable(event.getPoseStack().last(), buffers, cursor.subtract(camera), point.subtract(camera),
                                i == wraps.size() - 1 ? sag : Vec3.ZERO, 0, light);
                        cursor = point;
                    }
                    cable(event.getPoseStack().last(), buffers, cursor.subtract(camera),
                            end.subtract(direction.scale(back)).subtract(camera), wraps.isEmpty() ? sag : Vec3.ZERO, wave, light);
                    renderHookHead(event.getPoseStack(), buffers, end, direction, camera);
                }
            }
            if (local && apg && ApgWireTuner.previewing) {
                for (int side = 0; side < 2; side++) {
                    boolean left = side == 0;
                    if (!PrototypeOdmArms.holdsApgGun(player, left)) continue;
                    Vec3 forward = player.getViewVector(partial).scale(4);
                    Vec3 start = anchor(player, left, player.getEyePosition(partial).add(forward), partial, game, event, true, false);
                    cable(event.getPoseStack().last(), buffers, start.subtract(camera), start.add(forward).subtract(camera),
                            Vec3.ZERO, 0, LevelRenderer.getLightColor(game.level, BlockPos.containing(start)));
                }
            }
        }
        buffers.endBatch(RenderType.debugQuads());
        buffers.endBatch(CABLE);
    }

    private static Vec3 anchor(AbstractClientPlayer player, boolean left, Vec3 target, float partial, Minecraft game,
                               RenderLevelStageEvent event, boolean apg, boolean rig) {
        if (apg && PrototypeOdmArms.holdsApgGun(player, left)) {
            if (player == game.player && game.options.getCameraType().isFirstPerson())
                return ApgMuzzle.firstPerson(left, event.getCamera(), event.getProjectionMatrix());
            return PrototypeOdmArms.gripPosition(player, left, target, partial);
        }
        if (rig) {
            if (player == game.player && game.options.getCameraType().isFirstPerson()) {
                boolean main = left == (player.getMainArm() == HumanoidArm.LEFT);
                Vec3 hand = main ? BladeArmRenderer.apgFirstPersonHandOffsetMain : BladeArmRenderer.apgFirstPersonHandOffsetOff;
                if (hand != null) {
                    var offset = event.getCamera().rotation().transform(hand.toVector3f());
                    return event.getCamera().getPosition().add(new Vec3(offset));
                }
            }
            return PrototypeOdmArms.gripPosition(player, left, target, partial);
        }
        return belt(player, left, partial);
    }

    private static void cable(PoseStack.Pose pose, BufferSource buffers, Vec3 start, Vec3 end, Vec3 bend, float wave, int light) {
        Vec3 line = end.subtract(start);
        double distance = line.length();
        if (distance < 0.01) return;
        Vec3 axis = line.scale(1 / distance);
        Vec3 normal = perpendicular(axis, UP).normalize();
        Vec3 flex = bend.subtract(axis.scale(bend.dot(axis)));
        var buffer = buffers.getBuffer(CABLE);
        int segments = Math.min(SEGMENTS, Math.max(4, Mth.ceil(distance * 3)));
        double frequency = Math.clamp(distance / 4, 1, 7) * Math.PI * 2;
        Vec3 previous = start;
        Vec3 up = axis.cross(normal).normalize();
        Vec3[] crossSection = {normal, up, normal.scale(-1), up.scale(-1)};
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            double envelope = 4 * t * (1 - t);
            Vec3 point = start.add(line.scale(t)).add(flex.scale(envelope))
                    .add(normal.scale(Math.sin(t * frequency) * 0.3 * wave * envelope));
            float u0 = (float) ((i - 1) * distance / segments * 2);
            float u1 = (float) (i * distance / segments * 2);
            for (int face = 0; face < 4; face++) {
                Vec3 a = crossSection[face], b = crossSection[(face + 1) % 4];
                Vec3 n = a.add(b).normalize();
                Vec3 da = a.scale(WIDTH * .5), db = b.scale(WIDTH * .5);
                float v0 = face * .25F, v1 = v0 + .25F;
                cableVertex(buffer, pose, previous.add(da), n, u0, v0, light);
                cableVertex(buffer, pose, previous.add(db), n, u0, v1, light);
                cableVertex(buffer, pose, point.add(db), n, u1, v1, light);
                cableVertex(buffer, pose, point.add(da), n, u1, v0, light);
            }
            previous = point;
        }
    }

    private static Vec3 perpendicular(Vec3 axis, Vec3 normal) {
        Vec3 side = axis.cross(normal);
        if (side.lengthSqr() < 1e-8) side = axis.cross(UP);
        return side.lengthSqr() < 1e-8 ? axis.cross(EAST) : side;
    }

    private static void cableVertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 normal, float u, float v, int light) {
        buffer.addVertex(pose.pose(), (float) p.x, (float) p.y, (float) p.z).setColor(255, 255, 255, 255)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

   private static void renderHookHead(PoseStack poseStack, BufferSource bufferSource, Vec3 end, Vec3 aim, Vec3 cameraPos) {
      VertexConsumer buffer = bufferSource.getBuffer(RenderType.debugQuads());
      Matrix4f matrix = poseStack.last().pose();
      Vec3 o = end.subtract(cameraPos);
      Vec3 side = aim.cross(new Vec3(0.0, 1.0, 0.0));
      if (side.lengthSqr() < 1.0E-4) {
         side = aim.cross(new Vec3(1.0, 0.0, 0.0));
      }

      side = side.normalize();
      Vec3 up = side.cross(aim).normalize();

      for (Vec3 out : new Vec3[]{side, up}) {
         for (double[][] quad : HOOK_SHAPE) {
            Vec3[] p = new Vec3[4];

            for (int i = 0; i < 4; i++) {
               p[i] = o.add(aim.scale(quad[i][0])).add(out.scale(quad[i][1]));
            }

            face(buffer, matrix, p[0], p[1], p[2], p[3]);
         }
      }
   }

   private static void face(VertexConsumer buffer, Matrix4f matrix, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 p4) {
      Vec3 n = p2.subtract(p1).cross(p3.subtract(p1));
      if (n.lengthSqr() < 1.0E-12) {
         n = p3.subtract(p1).cross(p4.subtract(p1));
      }

      double light = n.lengthSqr() < 1.0E-12 ? 0.7 : 0.55 + 0.45 * Math.abs(n.normalize().dot(LIGHT));
      int r = (int)(HOOK_COLOR[0] * light);
      int g = (int)(HOOK_COLOR[1] * light);
      int b = (int)(HOOK_COLOR[2] * light);

      for (Vec3 p : new Vec3[]{p1, p2, p3, p4}) {
         buffer.addVertex(matrix, (float)p.x, (float)p.y, (float)p.z).setColor(r, g, b, 255);
      }
   }

}
