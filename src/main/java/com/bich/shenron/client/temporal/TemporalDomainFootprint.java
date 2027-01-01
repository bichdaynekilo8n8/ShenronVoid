package com.bich.shenron.client.temporal;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.temporal.TemporalDomain;
import com.bich.shenron.temporal.TemporalDomainClock;
import com.bich.shenron.world.altar.ArenaBoundary;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.List;

/** Horizontal intersection of the server cylinder with the arena's block footprint. */
final class TemporalDomainFootprint {
    static final double RADIUS = TemporalDomainClock.RADIUS;
    private static final int SIDES = 192;
    private static final int EDGES_PER_SECTION = 8;
    private static final Vec3[] CIRCLE = circle();

    record Edge(Surface a, Surface b, Vec3 inward) {}
    record Pillar(Surface base) {}

    static final class Surface {
        final Vec3 point;
        double height;

        Surface(Vec3 point) { this.point = point; }

        Vec3 raised(double offset) { return point.add(0, height + offset, 0); }
    }

    final List<Edge> edges = new ArrayList<>();
    final List<Pillar> pillars = new ArrayList<>();
    final List<List<Surface>> traces = new ArrayList<>();
    private final List<Surface> samples = new ArrayList<>();
    private final Area arena;
    final Vec3 origin;
    final double low, high;
    private final AABB[] sectionBounds;
    private final boolean[] visibleSections;
    private int nextSample;

    TemporalDomainFootprint(ClientLevel level, TemporalDomain.Field field) {
        origin = Vec3.atBottomCenterOf(field.center());
        var boundary = ArenaBoundary.forLayout(field.altarLayout());
        low = Math.max(level.getMinBuildHeight(), boundary == null ? level.getMinBuildHeight() : boundary.minY()) - origin.y;
        high = Math.min(level.getMaxBuildHeight(), boundary == null ? level.getMaxBuildHeight() : boundary.maxYExclusive()) - origin.y;
        if (boundary == null) {
            arena = null;
            addLoop(List.of(CIRCLE));
        } else {
            Path2D.Double footprint = new Path2D.Double();
            boundary.forEachRow((z, first, last) -> {
                double x0 = first - origin.x, x1 = last + 1.0 - origin.x, z0 = z - origin.z;
                footprint.moveTo(x0, z0);
                footprint.lineTo(x1, z0);
                footprint.lineTo(x1, z0 + 1);
                footprint.lineTo(x0, z0 + 1);
                footprint.closePath();
            });
            arena = new Area(footprint);
            Path2D.Double disk = new Path2D.Double();
            disk.moveTo(CIRCLE[0].x, CIRCLE[0].z);
            for (int i = 1; i < SIDES; i++) disk.lineTo(CIRCLE[i].x, CIRCLE[i].z);
            disk.closePath();
            arena.intersect(new Area(disk));
            polygonLoops();
        }
        sectionBounds = new AABB[(edges.size() + EDGES_PER_SECTION - 1) / EDGES_PER_SECTION];
        visibleSections = new boolean[sectionBounds.length];
        for (int i = 0; i < edges.size(); i++) {
            Edge edge = edges.get(i);
            int section = i / EDGES_PER_SECTION;
            var box = new AABB(origin.x + edge.a.point.x, origin.y + low, origin.z + edge.a.point.z,
                    origin.x + edge.b.point.x, origin.y + high, origin.z + edge.b.point.z);
            sectionBounds[section] = sectionBounds[section] == null ? box : sectionBounds[section].minmax(box);
        }
        for (int i = 0; i < sectionBounds.length; i++) sectionBounds[i] = sectionBounds[i].inflate(31, .5, 31);
        placePillars();
        for (int i = 0; i < 20; i++) {
            ArrayList<Surface> trace = new ArrayList<>(13);
            double angle = i * Math.TAU / 20;
            for (int step = 0; step <= 12; step++) {
                double distance = RADIUS * step / 12;
                double turn = angle + Math.sin(step * 1.4 + i * 3) * .054;
                var point = new Vec3(Math.cos(turn) * distance, 0, Math.sin(turn) * distance);
                if (!contains(point)) break;
                trace.add(sample(point));
            }
            if (trace.size() > 1) traces.add(trace);
        }
        sampleGround(level, 64);
    }

    boolean contains(Vec3 point) {
        return TemporalDomainClock.contains(point.x, point.z) && (arena == null || arena.contains(point.x, point.z));
    }

    boolean clipped() { return arena != null; }

    void cull(Frustum frustum) {
        for (int i = 0; i < sectionBounds.length; i++) visibleSections[i] = frustum.isVisible(sectionBounds[i]);
    }

    boolean visible(int edge) { return visibleSections[edge / EDGES_PER_SECTION]; }

    double clearance(Vec3 point) {
        if (!contains(point)) return 0;
        if (arena == null) return RADIUS - point.horizontalDistance();
        double closest = RADIUS * RADIUS;
        for (var edge : edges) {
            Vec3 a = edge.a.point, b = edge.b.point;
            double x = point.x - a.x, z = point.z - a.z, dx = b.x - a.x, dz = b.z - a.z;
            double along = Math.clamp((x * dx + z * dz) / (dx * dx + dz * dz), 0, 1);
            closest = Math.min(closest, (x - along * dx) * (x - along * dx) + (z - along * dz) * (z - along * dz));
        }
        return Math.sqrt(closest);
    }

    void sampleGround(ClientLevel level, int count) {
        if (samples.isEmpty()) return;
        for (int i = 0; i < Math.min(count, samples.size()); i++) {
            Surface sample = samples.get(nextSample);
            nextSample = (nextSample + 1) % samples.size();
            BlockPos pos = BlockPos.containing(origin.add(sample.point));
            if (!ChunkAvailability.hasChunk(level, pos)) continue;
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
            sample.height = Math.clamp(ground - origin.y, low, high - .15);
        }
    }

    private Surface sample(Vec3 point) {
        var surface = new Surface(point);
        surface.height = Math.clamp(0, low, high - .15);
        samples.add(surface);
        return surface;
    }

    private void polygonLoops() {
        var loop = new ArrayList<Vec3>();
        var point = new double[6];
        for (PathIterator path = arena.getPathIterator(null); !path.isDone(); path.next()) {
            int kind = path.currentSegment(point);
            if (kind == PathIterator.SEG_CLOSE) {
                addLoop(loop);
                loop.clear();
                continue;
            }
            Vec3 next = new Vec3(point[0], 0, point[1]);
            if (!loop.isEmpty() && loop.getLast().distanceToSqr(next) < 1e-10) continue;
            loop.add(next);
        }
    }

    private void addLoop(List<Vec3> points) {
        if (points.size() < 3) return;
        Surface first = sample(points.getFirst());
        Surface previous = first;
        for (int i = 0; i < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get((i + 1) % points.size());
            Vec3 delta = b.subtract(a);
            if (delta.lengthSqr() < 1e-10) continue;
            Vec3 inward = new Vec3(-delta.z, 0, delta.x).normalize();
            if (!contains(a.lerp(b, .5).add(inward.scale(.015)))) inward = inward.reverse();
            int divisions = Math.max(1, (int) Math.ceil(delta.length() / 5));
            for (int j = 1; j <= divisions; j++) {
                Surface next = i == points.size() - 1 && j == divisions ? first : sample(a.lerp(b, j / (double) divisions));
                edges.add(new Edge(previous, next, inward));
                previous = next;
            }
        }
    }

    private void placePillars() {
        double length = edges.stream().mapToDouble(edge -> edge.a.point.distanceTo(edge.b.point)).sum();
        if (length < 1) return;
        int count = Math.clamp((int) Math.round(length / 32), 4, 24);
        double step = length / count;
        double at = step * .5;
        double start = 0;
        for (var edge : edges) {
            double width = edge.a.point.distanceTo(edge.b.point);
            while (at < start + width) {
                Vec3 point = edge.a.point.lerp(edge.b.point, (at - start) / width).add(edge.inward.scale(1.5));
                if (contains(point)) pillars.add(new Pillar(sample(point)));
                at += step;
            }
            start += width;
        }
    }

    private static Vec3[] circle() {
        var points = new Vec3[SIDES];
        for (int i = 0; i < SIDES; i++) {
            double angle = i * Math.TAU / SIDES;
            points[i] = new Vec3(Math.cos(angle) * RADIUS, 0, Math.sin(angle) * RADIUS);
        }
        return points;
    }
}
