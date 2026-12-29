package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

import java.util.UUID;
import java.util.LinkedHashMap;

final class RelicHand {
    private static final LinkedHashMap<UUID, Socket[][]> SOCKETS = new LinkedHashMap<>(32, .75f, true);
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Vector4f TEMP = new Vector4f();

    private static final class Socket {
        final Vector4f point = new Vector4f();
        Vec3 camera;
        long tick, frame;
        int generation;
    }

    private RelicHand() {}

    static void clear() {
        SOCKETS.clear();
    }

    static void capture(ItemStack stack, ItemDisplayContext context, PoseStack pose, GeoBone bone) {
        var level = Minecraft.getInstance().level;
        if (stack == null || context == null || level == null || !CinematicRenderPipeline.primaryCamera()
                || CinematicRenderPipeline.pass() == RenderContext.Pass.GUI) return;
        int slot = switch (bone.getName()) {
            case "core" -> 0;
            case "abyssal_socket" -> 1;
            case "destruction_socket" -> 2;
            case "eternity_socket" -> 3;
            default -> -1;
        };
        int row = switch (context) {
            case FIRST_PERSON_LEFT_HAND -> 0;
            case FIRST_PERSON_RIGHT_HAND -> 1;
            case THIRD_PERSON_LEFT_HAND -> 2;
            case THIRD_PERSON_RIGHT_HAND -> 3;
            default -> -1;
        };
        if (slot < 0 || row < 0) return;
        var seal = stack.get(RelicComponents.SEAL.get());
        if (seal == null) return;
        var poses=SOCKETS.computeIfAbsent(seal,ignored -> new Socket[4][4]);
        if (SOCKETS.size()>32) SOCKETS.pollFirstEntry();
        if (poses[row][slot]==null) poses[row][slot]=new Socket();
        var socket = poses[row][slot];
        socket.camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        socket.tick = level.getGameTime();
        socket.frame = CinematicRenderPipeline.frameId();
        socket.generation = CinematicRenderPipeline.generation();
        pose.pushPose();
        try {
            RenderUtil.translateMatrixToBone(pose, bone);
            RenderUtil.translateToPivotPoint(pose, bone);
            socket.point.set(0, 0, 0, 1).mul(pose.last().pose());
            if (row < 2) socket.point.mul(RenderSystem.getModelViewMatrix()).mul(RenderSystem.getProjectionMatrix());
        } finally {
            pose.popPose();
        }
    }

    static void prepare(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.mainView()) return;
        INVERSE.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
    }

    static Vec3 chest(Player holder, float partial) {
        var yaw = Math.toRadians(Mth.rotLerp(partial, holder.yBodyRotO, holder.yBodyRot));
        return holder.getEyePosition(partial).add(-Math.sin(yaw) * .29 * holder.getScale(),
                -.37 * holder.getScale(), Math.cos(yaw) * .29 * holder.getScale());
    }

    static boolean held(Player holder) {
        return RealityFracture.isRelic(holder.getMainHandItem()) || RealityFracture.isRelic(holder.getOffhandItem());
    }

    static boolean offHand(Player holder) {
        return !RealityFracture.isRelic(holder.getMainHandItem()) && RealityFracture.isRelic(holder.getOffhandItem());
    }

    static Vec3 destination(Player holder, RelicEnergy energy, float partial) {
        if (!held(holder)) return chest(holder, partial);
        return destination(holder, offHand(holder), energy, partial);
    }

    static Vec3 destination(Player holder, UUID seal, RelicEnergy energy, float partial) {
        if (seal==null) return destination(holder,energy,partial);
        if (seal.equals(holder.getMainHandItem().get(RelicComponents.SEAL.get())))
            return destination(holder,false,energy,partial);
        if (seal.equals(holder.getOffhandItem().get(RelicComponents.SEAL.get())))
            return destination(holder,true,energy,partial);
        return chest(holder,partial);
    }

    static Vec3 destination(Player holder, boolean offHand, RelicEnergy energy, float partial) {
        if (!RealityFracture.isRelic(offHand ? holder.getOffhandItem() : holder.getMainHandItem()))
            return chest(holder, partial);
        var precise = capturedPosition(holder, offHand, partial, energy == null ? 0 : energy.ordinal() + 1);
        return precise != null ? precise : position(holder, offHand, partial);
    }

    static Vec3 position(Player holder, boolean offHand, float partial) {
        var captured = capturedPosition(holder, offHand, partial);
        if (captured != null) return captured;
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        int side = ((holder.getMainArm() == HumanoidArm.RIGHT) != offHand) ? 1 : -1;
        if (camera.getEntity() == holder && mc.options.getCameraType().isFirstPerson())
            return camera.getPosition().add(camera.getNearPlane().getPointOnPlane(.46F * side, -.5F).scale(12));
        double yaw = Math.toRadians(Mth.rotLerp(partial, holder.yBodyRotO, holder.yBodyRot));
        double scale = holder.getScale();
        return holder.getEyePosition(partial).add((-Math.cos(yaw)*side*.36-Math.sin(yaw)*.34)*scale,
                (holder.isCrouching()?-.45:-.56)*scale,(-Math.sin(yaw)*side*.36+Math.cos(yaw)*.34)*scale);
    }

    static Vec3 capturedPosition(Player holder, boolean offHand, float partial) {
        return capturedPosition(holder, offHand, partial, 0);
    }

    private static Vec3 capturedPosition(Player holder, boolean offHand, float partial, int slot) {
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        var item = offHand ? holder.getOffhandItem() : holder.getMainHandItem();
        boolean right = (holder.getMainArm() == HumanoidArm.RIGHT) != offHand;
        boolean first = camera.getEntity() == holder && mc.options.getCameraType().isFirstPerson();
        var poses = SOCKETS.get(item.get(RelicComponents.SEAL.get()));
        if (poses==null) return null;
        var socket = poses[(first ? 0 : 2) + (right ? 1 : 0)][slot];
        if (socket==null) return null;
        long elapsed = holder.level().getGameTime() - socket.tick;
        if (socket.generation != CinematicRenderPipeline.generation()
                || CinematicRenderPipeline.frameId() - socket.frame > 2 || !CinematicRenderPipeline.primaryCamera()
                || elapsed < 0 || elapsed > (first ? 2 : 1)) return null;
        TEMP.set(socket.point);
        if (first) TEMP.mul(INVERSE);
        if (!TEMP.isFinite() || TEMP.w <= 1.e-5F) return null;
        var at = (first ? camera.getPosition() : socket.camera).add(TEMP.x / TEMP.w, TEMP.y / TEMP.w, TEMP.z / TEMP.w);
        double scale = holder.getScale();
        return at.distanceToSqr(holder.getPosition(partial)) < 10 * scale * scale ? at : null;
    }
}
