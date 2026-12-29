package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.*;

/** Tick simulation shared by one-shot receipts and moving cinematic sockets. */
final class NativeSprites {
    private static final List<Mote> MOTES = new ArrayList<>();
    private static final Map<Object, Trail> TRAILS = new HashMap<>();
    private static final ArrayDeque<Mote> POOL = new ArrayDeque<>();
    private static final List<Mote> ORDERED = new ArrayList<>();
    private static final Map<Object, TrailRequest> TRAIL_REQUESTS = new LinkedHashMap<>();
    private static final Map<Object, Runnable> EMISSIONS = new LinkedHashMap<>();
    private static final Map<Object, Fade> FADES = new HashMap<>();
    private static ClientLevel world;
    private static long clock = Long.MIN_VALUE;

    private static class Mote {
        Object source;
        Vec3 previous, point, velocity;
        RenderType type;
        VfxMaterialRegistry material;
        int start, end, life, age;
        double size, gravity, drag, drift, phase;
        boolean smoke, collision;
        int atlasTile;
    }

    private record Fade(long start, int duration) {}

    private record Sample(long tick, Vec3 point) {}
    private record Trail(int life, double width, RenderType type, ArrayDeque<Sample> path) {}
    private record TrailRequest(Vec3 point, int life, double width, String texture) {}

    private static RenderType material(String path, VfxMaterialRegistry material) {
        return material.type(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                "shenronvoid", "textures/" + path + ".png"), com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
    }

    static void queue(ClientLevel level, Object source, Runnable emit) {
        bind(level);
        if (EMISSIONS.size() < 192) EMISSIONS.putIfAbsent(source, emit);
    }

    static void emit(ClientLevel level, Object source, long seed, boolean cue, Vec3 origin, Vec3 axis, String path, String shape,
                     int count, int ttl, double radius, double size, double speed, double gravity,
                     int start, int end, double spread, double drift, boolean smoke, boolean collision,
                     double drag, boolean cinematic) {
        emit(level, source, seed, cue, origin, axis, path, shape, count, ttl, radius, size, speed, gravity,
                start, end, spread, drift, smoke, collision, drag, cinematic, -1);
    }

    static void emitShared(ClientLevel level, Object source, long seed, Vec3 origin, Vec3 axis, int tile,
                           int count, int ttl, double radius, double size, double speed, double gravity,
                           int start, int end, double drag, boolean smoke) {
        if (count <= 0) return;
        emit(level, source, seed, !smoke, origin, axis, SharedVfxArt.MOTION, "CONE", count, ttl, radius,
                size, speed, gravity, start, end, smoke ? 72 : 61, smoke ? .012 : 0,
                smoke, true, drag, false, tile);
    }

    private static void emit(ClientLevel level, Object source, long seed, boolean cue, Vec3 origin, Vec3 axis,
                             String path, String shape, int count, int ttl, double radius, double size, double speed,
                             double gravity, int start, int end, double spread, double drift, boolean smoke,
                             boolean collision, double drag, boolean cinematic, int atlasTile) {
        if (level != world) return;
        var random = new SplittableRandom(seed);
        var material = smoke || atlasTile == 12 ? VfxMaterialRegistry.SOFT_SMOKE : VfxMaterialRegistry.ENERGY_GLOW;
        var type = material(path, material);
        var rotation = new Quaternionf();
        if (axis != null && Double.isFinite(axis.lengthSqr()) && axis.lengthSqr() > 1e-6)
            rotation.rotationTo(0, 1, 0, (float)axis.normalize().x, (float)axis.normalize().y, (float)axis.normalize().z);
        int cap = ShenronVisualBudget.liveParticles();
        if (!cue) cap -= cap / 4;
        for (int i = 0; i < count && MOTES.size() < cap; i++) {
            Mote m = POOL.pollFirst();
            if (m == null) m = new Mote();
            m.age = 0;
            m.atlasTile = atlasTile;
            double az = random.nextDouble() * Math.TAU;
            double r = Math.sqrt(random.nextDouble());
            double y = switch (shape) {
                case "SPHERE" -> random.nextDouble(-1, 1);
                case "RING" -> 0;
                default -> Math.cos(Math.toRadians(spread) * r);
            };
            Vec3 radial = new Vec3(Math.cos(az), 0, Math.sin(az));
            Vec3 unit = radial.scale(Math.sqrt(1 - y*y)).add(0, y, 0);
            Vec3 offset = switch (shape) {
                case "SPHERE" -> unit.scale(speed < 0 ? .68 + .32*r : r);
                case "RING" -> radial.scale(.7 + .3*r);
                default -> radial.scale(r);
            };
            m.source = source;
            m.previous = m.point = origin.add(new Vec3(rotation.transform(offset.toVector3f())).scale(radius));
            m.velocity = new Vec3(rotation.transform(unit.toVector3f())).scale(speed *
                    (cinematic ? .05 : random.nextDouble(.55, 1)));
            m.life = Math.max(1, (int)Math.round(ttl * random.nextDouble(cinematic ? .72 : .6, 1)));
            m.size = size * (cinematic ? random.nextDouble(.52, 1.28) : random.nextDouble(.65, 1));
            m.gravity = .04 * gravity;
            m.start = start;
            m.end = end;
            m.drag = drag;
            m.smoke = smoke;
            m.collision = collision;
            m.drift = drift;
            m.phase = az;
            m.type = type;
            m.material = material;
            MOTES.add(m);
        }
    }

    static void trail(ClientLevel level, Object source, Vec3 point, int life, double width, String texture) {
        bind(level);
        if (TRAIL_REQUESTS.size() < 128 || TRAIL_REQUESTS.containsKey(source))
            TRAIL_REQUESTS.put(source, new TrailRequest(point, life, width, texture));
    }

    private static void sample(Object source, TrailRequest request) {
        if (TRAILS.size() >= 128 && !TRAILS.containsKey(source)) return;
        Vec3 point = request.point;
        var trail = TRAILS.computeIfAbsent(source, k -> new Trail(request.life, request.width,
                material(request.texture, VfxMaterialRegistry.MAGIC_RIBBON), new ArrayDeque<>()));
        var path = trail.path;
        if (!path.isEmpty() && path.getLast().tick == clock) path.removeLast();
        if (!path.isEmpty() && point.distanceToSqr(path.getLast().point) > 32*32) path.clear();
        if (path.isEmpty() || point.distanceToSqr(path.getLast().point) >= .035*.035)
            path.addLast(new Sample(clock, point));
    }

    static void tick(ClientLevel level) {
        bind(level);
        if (level == null) return;
        long now = level.getGameTime();
        if (clock == now) return;
        TRAILS.values().removeIf(t -> {
            while (!t.path.isEmpty() && now - t.path.getFirst().tick > t.life) t.path.removeFirst();
            return t.path.isEmpty();
        });
        long elapsed = clock == Long.MIN_VALUE ? 0 : now - clock;
        clock = now;
        FADES.entrySet().removeIf(entry -> {
            var fade = entry.getValue();
            if (now < fade.start + fade.duration) return false;
            MOTES.removeIf(m -> entry.getKey().equals(m.source) && recycle(m));
            return true;
        });
        MOTES.removeIf(m -> {
            if (elapsed >= m.life - m.age) return recycle(m);
            for (int i = 0; i < elapsed; i++) {
                m.age++;
                m.previous = m.point;
                Vec3 next = m.point.add(m.velocity);
                if (m.atlasTile >= 0) {
                    if (!SharedVfxState.loaded(level, next)) return recycle(m);
                    if (m.smoke) {
                        double phase = m.age * .23 + m.phase;
                        next = next.add(Math.cos(phase) * m.drift, 0, Math.sin(phase) * m.drift);
                    }
                    var hit = SharedVfxState.clip(level, m.point, next);
                    if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                        var normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
                        m.point = hit.getLocation().add(normal.scale(.025));
                        m.velocity = m.velocity.subtract(normal.scale(m.velocity.dot(normal) * 1.38)).scale(.54);
                    } else m.point = next;
                } else if (m.collision && level.hasChunkAt(net.minecraft.core.BlockPos.containing(next))
                        && !level.getBlockState(net.minecraft.core.BlockPos.containing(next)).isAir()
                        && !level.noCollision(new net.minecraft.world.phys.AABB(next, next).inflate(.02))) {
                    m.velocity = m.velocity.multiply(.38, -.29, .38);
                } else m.point = next;
                m.velocity = m.velocity.add(0, -m.gravity, 0).scale(m.drag < 0 ? 1 : Math.max(0, 1 - m.drag));
            }
            return false;
        });
        TRAIL_REQUESTS.forEach(NativeSprites::sample);
        TRAIL_REQUESTS.clear();
        EMISSIONS.values().forEach(Runnable::run);
        EMISSIONS.clear();
    }

    private static void bind(ClientLevel level) {
        if (world != level || level != null && clock > level.getGameTime()) {
            clear();
            world = level;
        }
    }

    private static boolean recycle(Mote mote) {
        mote.source = null;
        mote.type = null;
        POOL.addLast(mote);
        return true;
    }

    static void stop(Object source) {
        MOTES.removeIf(m -> source.equals(m.source) && recycle(m));
        TRAILS.remove(source);
        TRAIL_REQUESTS.remove(source);
        EMISSIONS.remove(source);
        FADES.remove(source);
    }

    static void fade(Object source, long start, int duration) {
        if (MOTES.stream().anyMatch(mote -> source.equals(mote.source))) FADES.put(source, new Fade(start, duration));
    }

    static int liveCount() { return MOTES.size(); }

    static void clear() {
        MOTES.clear();
        TRAILS.clear();
        POOL.clear();
        ORDERED.clear();
        TRAIL_REQUESTS.clear();
        EMISSIONS.clear();
        FADES.clear();
        clock = Long.MIN_VALUE;
        world = null;
    }

    static void render(MultiBufferSource batch, PoseStack pose, RenderContext context, Frustum frustum) {
        if (world == null || world != context.level()) return;
        var eye = context.eye();
        float partial = context.partialTick();
        try {
            for (var t : TRAILS.values()) {
                Sample last = null;
                double prior = 0;
                for (var sample : t.path) {
                    double u = Math.clamp(1 - (clock + partial - sample.tick) / t.life, 0, 1);
                    if (last != null && visible(frustum, eye, last.point, sample.point, t.width))
                        CinematicMaterials.ribbon(batch.getBuffer(t.type), pose, last.point, sample.point,
                            eye, t.width * .5, t.width * .5, (float)prior, (float)u,
                            ((int)(170*prior)<<24)|0xffffff, ((int)(170*u)<<24)|0xffffff);
                    last = sample;
                    prior = u;
                }
            }
            ORDERED.addAll(MOTES);
            ORDERED.sort(Comparator.comparingDouble((Mote m) -> m.point.distanceToSqr(eye)).reversed());
            for (var m : ORDERED) {
                double age = m.age + partial;
                float t = (float)Math.min(1, age / m.life);
                Vec3 at = m.previous.lerp(m.point, partial);
                double phase = age * .27 + m.phase;
                if (m.drift > 0 && m.atlasTile < 0)
                    at = at.add(Math.cos(phase)*m.drift, Math.sin(phase)*.078, Math.sin(phase)*m.drift);
                int color = net.minecraft.util.FastColor.ARGB32.lerp(t, m.start, m.end);
                if (m.smoke) {
                    double fade = t < .19 ? t/.19 : t < .52 ? 1 - .227*(t-.19)/.33 : .773*(1-t)/.48;
                    color = (color & 0xffffff) | ((int)((m.start >>> 24)*fade)<<24);
                }
                var fade = FADES.get(m.source);
                if (fade != null) color = SharedVfxArt.color(color, (color >>> 24) / 255.0
                        * Math.clamp(1 - (clock + partial - fade.start) / fade.duration, 0, 1));
                double size = m.size;
                if (m.drag >= 0) size *= m.smoke ? .58 + .99*t : 1.4 - 1.04*t*t;
                if (!visible(frustum, eye, at, at, size * 1.5)) continue;
                var pos = BlockPos.containing(at);
                int light = world.hasChunkAt(pos) ? LevelRenderer.getLightColor(world, pos) : 0;
                if (m.atlasTile < 0) {
                    CinematicMaterials.mistCard(batch.getBuffer(m.type), pose, at, eye, size, size, phase, color,
                            m.material.light(light));
                } else {
                    int tile = m.smoke ? Math.min(7, (int) (t * 8)) : m.atlasTile;
                    CinematicMaterials.mistCard(batch.getBuffer(m.type), pose, at, eye, size, size, phase * .2, color,
                            m.material.light(light), SharedVfxArt.Uv.motion(tile));
                }
            }
        } finally {
            ORDERED.clear();
        }
    }

    static boolean visible(Frustum frustum, Vec3 eye, Vec3 a, Vec3 b, double radius) {
        var bounds = new AABB(a, b).inflate(radius);
        return bounds.distanceToSqr(eye) <= 96 * 96 && (frustum == null || bounds.contains(eye) || frustum.isVisible(bounds));
    }
}
