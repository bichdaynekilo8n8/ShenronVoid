package com.bich.shenron.odm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class BladeTrailClient {
    private static final long LIFETIME = 160_000_000L;
    private static final int MAX_SAMPLES = 10;
    private static final double MAX_DISTANCE_SQR = 52 * 52;
    private record Key(UUID player, HumanoidArm arm, boolean firstPerson) {}
    private record Sample(Vec3 base, Vec3 tip, long time) {}
    private static final Map<Key, ArrayDeque<Sample>> TRAILS = new HashMap<>();
    private static LivingEntity holder;

    private BladeTrailClient() {}
    public static void beginHeldItem(LivingEntity entity) { holder = entity; }
    public static void endHeldItem() { holder = null; }
    public static LivingEntity currentHolder() { return holder; }

    static boolean swinging(LivingEntity entity, HumanoidArm arm) {
        if (entity == null) return false;
        var slash = ODMAnimationHandler.currentSlash(entity);
        return slash != null ? !slash.holdingCharge() && ODMAnimationHandler.usesArm(entity, slash, arm)
                : entity.swinging && (arm == entity.getMainArm()) == (entity.swingingArm != InteractionHand.OFF_HAND);
    }

    static void sample(LivingEntity entity, HumanoidArm arm, Matrix4f matrix, Vector3f heel, Vector3f bladeTip,
                       boolean firstPerson) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (entity.distanceToSqr(camera.getPosition()) > MAX_DISTANCE_SQR) return;
        var start = matrix.transformPosition(heel, new Vector3f());
        var end = matrix.transformPosition(bladeTip, new Vector3f());
        if (firstPerson) {
            camera.rotation().transform(start.mul(-1, 1, -1));
            camera.rotation().transform(end.mul(-1, 1, -1));
        }
        Vec3 base = camera.getPosition().add(new Vec3(start));
        Vec3 tip = camera.getPosition().add(new Vec3(end));
        if (!Double.isFinite(base.lengthSqr()) || !Double.isFinite(tip.lengthSqr())) return;
        var points = TRAILS.computeIfAbsent(new Key(entity.getUUID(), arm, firstPerson), ignored -> new ArrayDeque<>());
        Sample previous = points.peekLast();
        long now = System.nanoTime();
        if (previous != null) {
            double gap = previous.tip().distanceToSqr(tip);
            if (now - previous.time() > LIFETIME || gap > 16) points.clear();
            else if (gap < 0.001 || now - previous.time() < 8_000_000L) return;
        }
        points.add(new Sample(base, tip, now));
        if (points.size() > MAX_SAMPLES) points.remove();
    }

    static void tick(Minecraft game) {
        long now = System.nanoTime();
        TRAILS.entrySet().removeIf(entry -> {
            var player = game.level.getPlayerByUUID(entry.getKey().player());
            if (player == null || !player.isAlive()) return true;
            var points = entry.getValue();
            while (!points.isEmpty() && now - points.getFirst().time() >= LIFETIME) points.removeFirst();
            return points.isEmpty();
        });
    }

    static void render(RenderLevelStageEvent event) {
        if (TRAILS.isEmpty()) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var buffer = buffers.getBuffer(type);
        var matrix = event.getPoseStack().last().pose();
        Vec3 camera = event.getCamera().getPosition();
        long now = System.nanoTime();
        var game = Minecraft.getInstance();
        boolean firstPerson = game.options.getCameraType().isFirstPerson();
        for (var entry : TRAILS.entrySet()) {
            if (game.player != null && entry.getKey().player().equals(game.player.getUUID())
                    && entry.getKey().firstPerson() != firstPerson) continue;
            var points = entry.getValue();
            Sample previous = null;
            for (Sample point : points) {
                if (now - point.time() >= LIFETIME || point.tip().distanceToSqr(camera) > MAX_DISTANCE_SQR) continue;
                if (previous != null) {
                    var a = previous.base().subtract(camera);
                    var b = previous.tip().subtract(camera);
                    var c = point.tip().subtract(camera);
                    var d = point.base().subtract(camera);
                    int oldAlpha = (int) (145 * (1 - (now - previous.time()) / (double) LIFETIME));
                    int alpha = (int) (145 * (1 - (now - point.time()) / (double) LIFETIME));
                    buffer.addVertex(matrix, (float) a.x, (float) a.y, (float) a.z).setColor(158, 219, 255, oldAlpha);
                    buffer.addVertex(matrix, (float) b.x, (float) b.y, (float) b.z).setColor(158, 219, 255, oldAlpha);
                    buffer.addVertex(matrix, (float) c.x, (float) c.y, (float) c.z).setColor(158, 219, 255, alpha);
                    buffer.addVertex(matrix, (float) d.x, (float) d.y, (float) d.z).setColor(158, 219, 255, alpha);
                }
                previous = point;
            }
        }
        buffers.endBatch(type);
    }

    static void clear() { TRAILS.clear(); endHeldItem(); }
}
