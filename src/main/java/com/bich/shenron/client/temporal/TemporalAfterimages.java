package com.bich.shenron.client.temporal;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.Phase5MirrorRenderer;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Immutable vertices captured AFTER GeckoLib has posed the real model. No ghost entities or animation replay. */
public final class TemporalAfterimages {
    private static final int MAX_SNAPSHOTS = 5, MAX_VERTICES = 40_000;
    private static final double RANGE_SQUARED = 58 * 58;
    private static final double LIFE = 9;
    private static final Map<ShenronBossEntity, Trail> TRAILS = new WeakHashMap<>();
    private TemporalAfterimages() { }
    private record Vertex(double x, double y, double z, int r, int g, int b, int a,
                          float u, float v, int overlayU, int overlayV, int lightU, int lightV,
                          float nx, float ny, float nz) { }
    private record Snapshot(double born, ResourceLocation texture, List<Vertex> vertices, Vec3 origin) { }
    private static final class Trail {
        final ArrayDeque<Snapshot> frames = new ArrayDeque<>();
        long captured = Long.MIN_VALUE;
        long rendered = Long.MIN_VALUE;
        int generation = CinematicRenderPipeline.generation();
        boolean valid() {
            if (generation == CinematicRenderPipeline.generation()) return true;
            generation = CinematicRenderPipeline.generation();
            frames.clear();
            captured = rendered = Long.MIN_VALUE;
            return false;
        }
        Vec3 position;
        float yaw, pitch;
    }
    public static final class Capture {
        private final ShenronBossEntity boss;
        private final ResourceLocation texture;
        private final double now;
        private final Vec3 origin;
        private final List<Vertex> vertices = new ArrayList<>();
        private MultiBufferSource sink;
        private RenderType skinType;
        private Vec3 camera;
        private Recorder recorder;
        private Capture(ShenronBossEntity boss, ResourceLocation texture, double now, Vec3 origin) {
            this.boss = boss; this.texture = texture; this.now = now; this.origin = origin;
        }
        public MultiBufferSource buffers(MultiBufferSource target, RenderType mainType) {
            sink = target;
            skinType = mainType;
            camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            return type -> {
                if (type != mainType) return target.getBuffer(type);
                // Capture the body without retaining a real BufferBuilder.
                // GeckoLib switches render layers while posing the same model;
                // any previously acquired builder can have been endBatch()'d.
                if (recorder == null) recorder = new Recorder(vertices, camera);
                return recorder;
            };
        }
        public void finish() {
            if (recorder != null) recorder.flush();
            if (vertices.isEmpty()) return;
            // Replay the full body as a single batch after GeckoLib has finished
            // all layer switches. No stale BufferBuilder is ever held by Recorder.
            VertexConsumer out = sink.getBuffer(skinType);
            for (Vertex v : vertices) {
                out.addVertex((float) (v.x - camera.x), (float) (v.y - camera.y), (float) (v.z - camera.z))
                        .setColor(v.r, v.g, v.b, v.a).setUv(v.u, v.v)
                        .setUv1(v.overlayU, v.overlayV).setUv2(v.lightU, v.lightV)
                        .setNormal(v.nx, v.ny, v.nz);
            }
            Trail trail = TRAILS.computeIfAbsent(boss, ignored -> new Trail());
            // Limit cached ghosts, never the real body's geometry.
            trail.frames.addFirst(new Snapshot(now, texture,
                    List.copyOf(vertices.subList(0, Math.min(vertices.size(), MAX_VERTICES))), origin));
            int limit = boss.isPhase5Mirror() ? 3 : MAX_SNAPSHOTS;
            while (trail.frames.size() > limit) trail.frames.removeLast();
        }
    }
    public static Capture begin(ShenronBossEntity boss, float partial, ResourceLocation texture) {
        if (!CinematicRenderPipeline.mainView()) return null;
        if (!visible(boss)) { TRAILS.remove(boss); return null; }
        boolean mirror = boss.isPhase5Mirror();
        if (mirror && !TRAILS.containsKey(boss)
                && TRAILS.keySet().stream().filter(ShenronBossEntity::isPhase5Mirror).count() >= 6) return null;
        Trail trail = TRAILS.computeIfAbsent(boss, ignored -> new Trail());
        trail.valid();
        long tick = boss.level().getGameTime();
        if (trail.captured != Long.MIN_VALUE && tick - trail.captured < (mirror ? 3 : 2)) return null;
        if (trail.captured != Long.MIN_VALUE && tick - trail.captured >= LIFE) trail.frames.clear();
        trail.captured = tick;
        Vec3 at = boss.getPosition(partial);
        float yaw = Mth.rotLerp(partial, boss.yBodyRotO, boss.yBodyRot);
        float pitch = boss.getViewXRot(partial);
        if (trail.position != null) {
            double distance = trail.position.distanceToSqr(at);
            if (distance > 25) trail.frames.clear();
            if (!mirror && distance < .013 && Math.abs(Mth.wrapDegrees(yaw - trail.yaw)) < 2.5F
                    && Math.abs(pitch - trail.pitch) < 2.5F) return null;
        }
        trail.position = at;
        trail.yaw = yaw;
        trail.pitch = pitch;
        return new Capture(boss, texture, tick + partial, at);
    }
    public static void render(ShenronBossEntity boss, float partial, MultiBufferSource buffers) {
        if (!CinematicRenderPipeline.mainView()) return;
        if (!visible(boss)) { TRAILS.remove(boss); return; }
        Trail trail = TRAILS.get(boss);
        if (trail == null || !trail.valid() || trail.frames.isEmpty()
                || trail.rendered == CinematicRenderPipeline.frameId()) return;
        trail.rendered = CinematicRenderPipeline.frameId();
        double now = boss.level().getGameTime() + partial;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (boss.isPhase5Mirror()) {
            renderMirror(boss, partial, trail, now, camera, buffers);
            return;
        }
        Snapshot near = null, far = null;
        for (Snapshot frame : trail.frames) {
            double age = now - frame.born;
            if (age >= 3 && age < 5.5 && near == null) near = frame;
            if (age >= 5.5 && age <= 8.99 && far == null) far = frame;
        }
        draw(far, now, camera, buffers, false);
        draw(near, now, camera, buffers, true);
    }

    private static void renderMirror(ShenronBossEntity mirror, float partial, Trail trail, double now,
                                     Vec3 camera, MultiBufferSource buffers) {
        Vec3 current = mirror.getPosition(partial);
        var latest = trail.frames.getFirst();
        if (now - latest.born < 7 && current.distanceToSqr(latest.origin) < 25) {
            Vec3 right = Phase5MirrorRenderer.paneRight(current, camera);
            Vec3 normal = new Vec3(right.z, 0, -right.x);
            double scale = mirror.getScale();
            Vec3 pane = Phase5MirrorRenderer.paneBase(current, right, scale).subtract(camera);
            VertexConsumer out = buffers.getBuffer(Phase5MirrorRenderer.echoMaterial(latest.texture));
            double limit = .56 * scale;
            for (Vertex vertex : latest.vertices) {
                double dx = vertex.x - latest.origin.x, dz = vertex.z - latest.origin.z;
                double localHeight = (vertex.y - latest.origin.y) / scale;
                double ripple = Math.sin(localHeight * 8 - now * .38);
                double h = -(dx * right.x + dz * right.z) * .58 + ripple * .032 * scale;
                double across = Math.clamp(h, -limit, limit);
                double height = Math.clamp((localHeight * .56 + .11) * scale, .045, 1.43 * scale);
                double depth = .025 + .07 * (dx * normal.x + dz * normal.z);
                int alpha = (int) (vertex.a * (.64 + .09 * ripple) * Math.clamp(1.8 - Math.abs(h) / limit, 0, 1));
                echoVertex(out, vertex, pane.x + right.x * across + normal.x * depth,
                        pane.y + height, pane.z + right.z * across + normal.z * depth, alpha, 167, 180);
            }
        }
        for (var frames = trail.frames.descendingIterator(); frames.hasNext();) {
            Snapshot frame = frames.next();
            double age = now - frame.born;
            double travel = current.distanceToSqr(frame.origin);
            if (age < 2.5 || age >= LIFE || travel < .09 || travel > 25) continue;
            VertexConsumer out = buffers.getBuffer(Phase5MirrorRenderer.echoMaterial(frame.texture));
            double fade = .36 * (1 - age / LIFE);
            for (Vertex vertex : frame.vertices)
                echoVertex(out, vertex, vertex.x - camera.x, vertex.y - camera.y, vertex.z - camera.z,
                        (int) (vertex.a * fade), 187, 132);
        }
    }

    private static void echoVertex(VertexConsumer out, Vertex vertex, double x, double y, double z,
                                   int alpha, int red, int green) {
        out.addVertex((float) x, (float) y, (float) z)
                .setColor(vertex.r * red / 255, vertex.g * green / 255, vertex.b, alpha)
                .setUv(vertex.u, vertex.v).setUv1(vertex.overlayU, vertex.overlayV).setUv2(240, 240)
                .setNormal(vertex.nx, vertex.ny, vertex.nz);
    }

    private static void draw(Snapshot frame, double now, Vec3 camera, MultiBufferSource buffers, boolean near) {
        if (frame == null) return;
        double fade = Math.clamp((LIFE - (now - frame.born)) / 6, 0, 1);
        int alpha = (int) (118 * fade);
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(frame.texture));
        for (Vertex v : frame.vertices) {
            out.addVertex((float) (v.x - camera.x), (float) (v.y - camera.y), (float) (v.z - camera.z))
                    .setColor(v.r * (near ? 135 : 202) / 255, v.g * (near ? 225 : 156) / 255, v.b,
                            v.a * alpha / 255).setUv(v.u, v.v)
                    .setUv1(v.overlayU, v.overlayV).setUv2(240, 240).setNormal(v.nx, v.ny, v.nz);
        }
    }

    private static boolean visible(ShenronBossEntity boss) {
        var viewer = Minecraft.getInstance().player;
        if (viewer == null || boss.isInvisible()) return false;
        if (boss.isPhase5Mirror()) return boss.isAlive() && !boss.isRemoved() && boss.distanceToSqr(viewer) < 38 * 38;
        return TemporalDominion.active(boss) && boss.distanceToSqr(viewer) < RANGE_SQUARED;
    }

    static void prune(ClientLevel level, long now) {
        TRAILS.entrySet().removeIf(entry -> {
            var boss = entry.getKey();
            return boss == null || boss.level() != level || !visible(boss)
                    || now - entry.getValue().captured > LIFE + 1;
        });
    }
    public static void clear() { TRAILS.clear(); }

    private static final class Recorder implements VertexConsumer {
        final List<Vertex> vertices;
        final Vec3 camera;
        boolean pending;
        float x,y,z,u,v,nx,ny,nz;
        int r=255,g=255,b=255,a=255,ou,ov,lu,lv;
        Recorder(List<Vertex> vertices, Vec3 camera) {
            this.vertices=vertices; this.camera=camera;
        }
        void flush() {
            if (pending) vertices.add(new Vertex(x+camera.x,y+camera.y,z+camera.z,
                    r,g,b,a,u,v,ou,ov,lu,lv,nx,ny,nz));
            pending=false;
        }
        @Override public VertexConsumer addVertex(float x,float y,float z) {
            flush();
            this.x=x;this.y=y;this.z=z;pending=true;return this;
        }
        @Override public VertexConsumer setColor(int r,int g,int b,int a) {
            this.r=r;this.g=g;this.b=b;this.a=a;return this;
        }
        @Override public VertexConsumer setUv(float u,float v) {this.u=u;this.v=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v) {ou=u;ov=v;return this;}
        @Override public VertexConsumer setUv2(int u,int v) {lu=u;lv=v;return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z) {nx=x;ny=y;nz=z;return this;}
    }
}
