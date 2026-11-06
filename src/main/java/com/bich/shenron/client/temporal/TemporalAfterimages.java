package com.bich.shenron.client.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Immutable vertices captured AFTER GeckoLib has posed the real model. No ghost entities or animation replay. */
public final class TemporalAfterimages {
    private static final int MAX_SNAPSHOTS = 6, MAX_VERTICES = 40_000;
    private static final double LIFE = 9;
    private static final Map<ShenronBossEntity, Trail> TRAILS = new WeakHashMap<>();
    private TemporalAfterimages() { }
    private record Vertex(double x, double y, double z, int r, int g, int b, int a,
                          float u, float v, int overlayU, int overlayV, int lightU, int lightV,
                          float nx, float ny, float nz) { }
    private record Snapshot(double born, ResourceLocation texture, List<Vertex> vertices) { }
    private static final class Trail {
        final ArrayDeque<Snapshot> frames = new ArrayDeque<>();
        long captured = Long.MIN_VALUE;
        Vec3 position;
    }
    public static final class Capture {
        private final ShenronBossEntity boss;
        private final ResourceLocation texture;
        private final double now;
        private final List<Vertex> vertices = new ArrayList<>();
        private MultiBufferSource sink;
        private RenderType skinType;
        private Vec3 camera;
        private Recorder recorder;
        private Capture(ShenronBossEntity boss, ResourceLocation texture, double now) {
            this.boss = boss; this.texture = texture; this.now = now;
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
                    List.copyOf(vertices.subList(0, Math.min(vertices.size(), MAX_VERTICES)))));
            while (trail.frames.size() > MAX_SNAPSHOTS) trail.frames.removeLast();
        }
    }
    public static Capture begin(ShenronBossEntity boss, float partial, ResourceLocation texture) {
        if (!TemporalDominion.active(boss)) { TRAILS.remove(boss); return null; }
        Trail trail = TRAILS.computeIfAbsent(boss, ignored -> new Trail());
        long tick = boss.level().getGameTime();
        if (trail.captured == tick) return null;
        trail.captured = tick;
        Vec3 at = boss.getPosition(partial);
        if (trail.position != null && trail.position.distanceToSqr(at) < .015) return null;
        trail.position = at;
        return new Capture(boss, texture, tick + partial);
    }
    public static void render(ShenronBossEntity boss, float partial, MultiBufferSource buffers) {
        if (!TemporalDominion.active(boss)) { TRAILS.remove(boss); return; }
        Trail trail = TRAILS.get(boss);
        if (trail == null) return;
        double now = boss.level().getGameTime() + partial;
        trail.frames.removeIf(frame -> now - frame.born >= LIFE);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (Snapshot frame : trail.frames) {
            float fade = (float) Math.max(0, 1 - (now - frame.born) / LIFE);
            int alpha = Math.round(78 * fade * fade);
            VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(frame.texture));
            for (Vertex v : frame.vertices) {
                out.addVertex((float) (v.x - camera.x), (float) (v.y - camera.y), (float) (v.z - camera.z))
                        .setColor(v.r, v.g, v.b, v.a * alpha / 255).setUv(v.u, v.v)
                        .setUv1(v.overlayU, v.overlayV).setUv2(240, 240).setNormal(v.nx, v.ny, v.nz);
            }
        }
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
