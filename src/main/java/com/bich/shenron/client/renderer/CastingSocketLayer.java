package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.CastingSockets;
import com.bich.shenron.combat.CastingSockets.Socket;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.Map;
import java.util.WeakHashMap;

/** Captures sockets during the animated bone walk, including Gecko transitions and renderer transforms. */
public final class CastingSocketLayer<T extends LivingEntity & GeoAnimatable> extends GeoRenderLayer<T> {
    private static final class Sample {
        long frame, view, tick;
        int generation;
        final Vec3[] points = new Vec3[Socket.values().length];
        Sample begin() {
            java.util.Arrays.fill(points, null);
            tick = net.minecraft.client.Minecraft.getInstance().level.getGameTime();
            frame = CinematicRenderPipeline.frameId();
            view = CinematicRenderPipeline.viewId();
            generation = CinematicRenderPipeline.generation();
            return this;
        }
        boolean current() {
            return frame == CinematicRenderPipeline.frameId() && view == CinematicRenderPipeline.viewId()
                    && generation == CinematicRenderPipeline.generation() && CinematicRenderPipeline.mainView();
        }
    }
    private static final Map<LivingEntity, Sample> SAMPLES = new WeakHashMap<>();
    private static final CastingSockets.Attachment[] LINDVER = attachments(true);

    private static final Socket[] DEBUG_SOCKETS = {Socket.PALM_R, Socket.PALM_L, Socket.FIST_R,
            Socket.FIST_L, Socket.FINGER_R, Socket.FINGER_L, Socket.CHEST, Socket.MOUTH, Socket.BODY};

    private final Matrix4f inverse = new Matrix4f();
    private final Vector3f scratch = new Vector3f();
    private CastingSockets.Attachment first, second;
    private Vec3 feet, a, b;
    private T actor;
    private Socket socket;
    private boolean shenron;
    private final CastingSockets.Attachment[] joints = new CastingSockets.Attachment[Socket.values().length];
    private final Vec3[] points = new Vec3[joints.length];

    CastingSocketLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    private static CastingSockets.Attachment[] attachments(boolean lindver) {
        var values = new CastingSockets.Attachment[Socket.values().length];
        for (Socket socket : Socket.values()) {
            switch (socket) {
                case DUAL_PALM, DUAL_CAST, GROUND, SKY, TARGET, FIST_L, FIST_R, FINGER_L, FINGER_R -> {}
                default -> values[socket.ordinal()] = CastingSockets.attachment(lindver, socket);
            }
        }
        return values;
    }

    static Vec3 recent(LivingEntity actor, Socket socket) {
        var sample = SAMPLES.get(actor);
        if (sample == null || sample.generation != CinematicRenderPipeline.generation()) return null;
        long age = actor.level().getGameTime() - sample.tick;
        return age >= 0 && age <= 1 ? sample.points[socket.ordinal()] : null;
    }

    public static Vec3 point(LivingEntity actor, Socket socket, float partial, Vec3 fallback) {
        if (actor == null || !actor.isAlive()) return fallback;
        Sample sample = SAMPLES.get(actor);
        if (sample != null && sample.current()) {
            Vec3 measured = sample.points[socket.ordinal()];
            if (measured != null) return measured;
        }
        if (actor instanceof ShenronBossEntity boss) {
            var shared = CastingSockets.interpolated(boss, socket, partial);
            return shared != null ? shared.point() : fallback;
        }
        return fallback;
    }

    void begin(T entity, PoseStack stack, float partial, Socket wanted, Vec3 renderOffset) {
        actor = null;
        if (!CinematicRenderPipeline.mainView() || !entity.isAlive()) return;
        if (wanted == null && (!(entity instanceof ShenronBossEntity boss) || !boss.hasShield())) {
            SAMPLES.remove(entity);
            return;
        }
        actor = entity;
        socket = wanted;
        feet = entity.getPosition(partial).add(renderOffset);
        inverse.set(stack.last().pose()).invert();
        shenron = entity instanceof ShenronBossEntity;
        if (entity instanceof ShenronBossEntity boss) {
            if (boss.socketCast() == CastingSockets.ShenronCast.SLASH
                    || boss.socketCast() == CastingSockets.ShenronCast.HEAL) {
                actor = null;
                return;
            }
            java.util.Arrays.fill(joints, null);
            java.util.Arrays.fill(points, null);
            boolean debug = net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes();
            for (Socket member : DEBUG_SOCKETS) {
                if (debug || member == wanted || member == Socket.BODY && boss.hasShield()
                        || wanted == Socket.DUAL_PALM || wanted == Socket.DUAL_CAST)
                    joints[member.ordinal()] = CastingSockets.shenronAttachment(boss, member);
            }
        } else {
            first = LINDVER[(socket == Socket.DUAL_PALM ? Socket.PALM_R : socket).ordinal()];
            second = socket == Socket.DUAL_PALM ? LINDVER[Socket.PALM_L.ordinal()] : null;
        }
        a = b = null;
    }

    @Override
    public void renderForBone(PoseStack stack, T entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
        if (actor != entity) return;
        if (shenron) {
            for (Socket member : DEBUG_SOCKETS) {
                int i = member.ordinal();
                if (points[i] == null && joints[i] != null && joints[i].bone().equals(bone.getName()))
                    points[i] = point(stack, bone, joints[i].offset());
            }
            return;
        }
        if (a == null && first != null && first.bone().equals(bone.getName())) a = point(stack, bone, first.offset());
        if (b == null && second != null && second.bone().equals(bone.getName())) b = point(stack, bone, second.offset());
    }

    private Vec3 point(PoseStack stack, GeoBone bone, Vec3 offset) {
        stack.last().pose().transformPosition((float) (bone.getPivotX() + offset.x) / 16,
                (float) (bone.getPivotY() + offset.y) / 16, (float) (bone.getPivotZ() + offset.z) / 16, scratch);
        inverse.transformPosition(scratch);
        return feet.add(scratch.x, scratch.y, scratch.z);
    }

    void finish(float partial, PoseStack stack, MultiBufferSource buffers) {
        if (actor instanceof ShenronBossEntity boss) {
            var measuredPoints = SAMPLES.computeIfAbsent(actor, ignored -> new Sample()).begin().points;
            boolean debug = net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes();
            for (Socket member : DEBUG_SOCKETS) {
                Vec3 measured = points[member.ordinal()];
                if (measured == null) continue;
                measuredPoints[member.ordinal()] = measured;
                if (!debug) continue;
                var frame = CastingSockets.renderFrame(boss, member, partial, partial);
                if (frame == null) continue;
                Vec3 actual = measured.subtract(feet);
                Vec3 shared = frame.point().subtract(feet);
                var lines = buffers.getBuffer(RenderType.lines());
                net.minecraft.client.renderer.LevelRenderer.renderLineBox(stack, lines,
                        new net.minecraft.world.phys.AABB(actual, actual).inflate(.025), .25F, .8F, 1, 1);
                net.minecraft.client.renderer.LevelRenderer.renderLineBox(stack, lines,
                        new net.minecraft.world.phys.AABB(shared, shared).inflate(.035), .2F, 1, .25F, 1);
            }
            var left = measuredPoints[Socket.PALM_L.ordinal()];
            var right = measuredPoints[Socket.PALM_R.ordinal()];
            if (left != null && right != null)
                measuredPoints[Socket.DUAL_PALM.ordinal()] = left.lerp(right, .5);
        } else if (actor != null && a != null && (second == null || b != null)) {
            Vec3 point = b == null ? a : a.lerp(b, .5);
            SAMPLES.computeIfAbsent(actor, ignored -> new Sample()).begin().points[socket.ordinal()] = point;
            if (net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()) {
                Vec3 at = point.subtract(feet);
                net.minecraft.client.renderer.LevelRenderer.renderLineBox(stack, buffers.getBuffer(RenderType.lines()),
                        new net.minecraft.world.phys.AABB(at, at).inflate(.025), .25F, .8F, 1, 1);
            }
        }
        actor = null;
    }

    void reset() {
        actor = null;
    }
}
