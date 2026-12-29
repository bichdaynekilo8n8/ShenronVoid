package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.AbsoluteCommandRules;
import com.bich.shenron.world.altar.ArenaBoundary;
import net.minecraft.world.phys.Vec3;

import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/** The original target-selection square, clipped to the authored altar footprint when applicable. */
final class AbsoluteCommandFootprint {
    record Edge(Vec3 from, Vec3 to) {}

    private final Area arena;
    private final List<Edge> perimeter;
    private int cachedRadius = -1;
    private List<Edge> wave;

    AbsoluteCommandFootprint(Vec3 origin, int layout) {
        ArenaBoundary boundary = ArenaBoundary.forLayout(layout);
        if (boundary == null) arena = null;
        else {
            var path = new Path2D.Double();
            double radius = AbsoluteCommandRules.HALF_WIDTH;
            boundary.forEachRow((z, first, last) -> {
                double x0 = Math.max(-radius, first - origin.x), x1 = Math.min(radius, last + 1 - origin.x);
                double z0 = Math.max(-radius, z - origin.z), z1 = Math.min(radius, z + 1 - origin.z);
                if (x0 >= x1 || z0 >= z1) return;
                path.moveTo(x0, z0);
                path.lineTo(x1, z0);
                path.lineTo(x1, z1);
                path.lineTo(x0, z1);
                path.closePath();
            });
            arena = new Area(path);
        }
        perimeter = outline(AbsoluteCommandRules.HALF_WIDTH);
    }

    List<Edge> perimeter() { return perimeter; }

    List<Edge> expanding(double radius) {
        if (arena == null) return outline(radius);
        // The clipped front only needs a new polygon after moving into the next block band.
        int step = (int) Math.ceil(radius);
        if (step != cachedRadius) {
            cachedRadius = step;
            wave = step >= AbsoluteCommandRules.HALF_WIDTH ? perimeter : outline(step);
        }
        return wave;
    }

    private List<Edge> outline(double radius) {
        if (arena == null) {
            var nw = new Vec3(-radius, 0, -radius);
            var ne = new Vec3(radius, 0, -radius);
            var sw = new Vec3(-radius, 0, radius);
            var se = new Vec3(radius, 0, radius);
            return List.of(new Edge(nw, ne), new Edge(ne, se), new Edge(se, sw), new Edge(sw, nw));
        }
        var clip = new Area(new Rectangle2D.Double(-radius, -radius, radius * 2, radius * 2));
        clip.intersect(arena);
        var edges = new ArrayList<Edge>();
        double[] point = new double[6];
        Vec3 start = Vec3.ZERO, previous = Vec3.ZERO;
        for (var cursor = clip.getPathIterator(null); !cursor.isDone(); cursor.next()) {
            int type = cursor.currentSegment(point);
            if (type == PathIterator.SEG_MOVETO) start = previous = new Vec3(point[0], 0, point[1]);
            else {
                Vec3 next = type == PathIterator.SEG_CLOSE ? start : new Vec3(point[0], 0, point[1]);
                if (!previous.equals(next)) edges.add(new Edge(previous, next));
                previous = next;
            }
        }
        return edges;
    }
}
