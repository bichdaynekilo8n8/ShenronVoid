package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.WeakHashMap;

/** World sockets sampled during the primary GeckoLib bone walk. */
final class LindverRigSockets<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    enum Socket { SWORD, CLAW, CLAW_OUTER, LEFT_WING, RIGHT_WING, HAND }
    private record Sample(Vec3 point, Vec3 origin, long tick, int generation) {}
    private static final class Pose {
        final Sample[] samples = new Sample[Socket.values().length];
        int epoch;
    }
    private static final WeakHashMap<Entity, Pose> poses = new WeakHashMap<>();
    private final Matrix4f inverse = new Matrix4f();
    private final Vector3f point = new Vector3f();
    private T actor;
    private Vec3 origin;

    LindverRigSockets(GeoRenderer<T> renderer) { super(renderer); }

    static void clear() { poses.clear(); }
    static void invalidate(Entity actor) {
        var pose = poses.get(actor);
        if (pose == null) return;
        java.util.Arrays.fill(pose.samples, null);
        pose.epoch++;
    }

    static int trailEpoch(Entity entity) {
        var pose = poses.get(entity);
        return pose == null ? 0 : pose.epoch;
    }

    static Vec3 recent(Entity entity, Socket socket) {
        var pose = poses.get(entity);
        var sample = pose == null ? null : pose.samples[socket.ordinal()];
        if (sample == null || sample.generation != CinematicRenderPipeline.generation()
                || entity.level().getGameTime() - sample.tick > 2
                || entity.position().distanceToSqr(sample.origin) > 16 * 16) return null;
        return sample.point;
    }

    static VfxAttachment.Bone bone(Entity actor, Socket socket) {
        return new VfxAttachment.Bone(actor, socket.name(), Vec3.ZERO, (entity, name, offset) -> {
            var position = recent(actor, socket);
            return position == null ? null : new VfxAttachment.Pose(position, actor.getYRot());
        });
    }

    void begin(T entity, float partial, PoseStack stack) {
        actor = CinematicRenderPipeline.mainView() && !ShaderPackState.shadowPass() ? entity : null;
        if (actor == null) return;
        inverse.set(stack.last().pose()).invert();
        origin = entity.getPosition(partial);
    }

    void end() { actor = null; }

    @Override
    public void renderForBone(PoseStack stack, T entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
        if (actor != entity || bone.isHidden() || LindverAfterimages.replaying()) return;
        Socket socket = switch (bone.getName()) {
            case "RightHandLocator" -> Socket.HAND;
            case LindverWeaponDefinition.ROOT_BONE -> Socket.SWORD;
            case "ysmGlowLeftClaw_Mid_2" -> Socket.CLAW;
            case "ysmGlowLeftClaw_Right_2" -> Socket.CLAW_OUTER;
            case "Left_Wing_3_1" -> Socket.LEFT_WING;
            case "Right_Wing_3_1" -> Socket.RIGHT_WING;
            default -> null;
        };
        if (socket == null) return;
        stack.pushPose();
        try {
            RenderUtil.translateToPivotPoint(stack, bone);
            float y = switch (socket) {
                case SWORD -> (float) LindverWeaponDefinition.NATIVE_TIP;
                case CLAW, CLAW_OUTER -> -.21F;
                default -> 0;
            };
            float x = socket == Socket.CLAW || socket == Socket.CLAW_OUTER ? .05F : 0;
            stack.last().pose().transformPosition(x, y, 0, point);
            inverse.transformPosition(point);
            var pose = poses.computeIfAbsent(entity, ignored -> new Pose());
            var previous = pose.samples[socket.ordinal()];
            if (previous != null && origin.distanceToSqr(previous.origin) > 16 * 16) invalidate(entity);
            pose.samples[socket.ordinal()] = new Sample(origin.add(point.x, point.y, point.z),
                    origin, entity.level().getGameTime(), CinematicRenderPipeline.generation());
        } finally {
            stack.popPose();
        }
    }
}
