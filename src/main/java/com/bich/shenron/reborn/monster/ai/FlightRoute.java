package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Incremental local A* on a 3D lattice. Only edges actually popped from the queue cost a sweep. */
final class FlightRoute {
    private static final int GRID = 8, LIMIT = 96;
    private static final int[][] LINKS = {{1,0,0},{-1,0,0},{0,0,1},{0,0,-1},
            {1,0,1},{1,0,-1},{-1,0,1},{-1,0,-1},{0,1,0},{0,-1,0},
            {1,1,0},{-1,1,0},{0,1,1},{0,1,-1},{1,-1,0},{-1,-1,0},{0,-1,1},{0,-1,-1}};
    private record Node(BlockPos cell, Vec3 point, FlightPose facing, Node parent, double cost, double score) {}
    private final PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::score));
    private final Set<BlockPos> closed = new HashSet<>();
    private final Deque<Vec3> route = new ArrayDeque<>();
    private final Map<Long,Integer> heights = new HashMap<>();
    private long refresh, deadline, retry;
    private int probes;
    int replans;
    private Vec3 destination, end;
    private Node best;

    int surface(ServerLevel l, Vec3 at, long now) {
        if (now >= refresh || heights.size() >= 64) {
            heights.clear();
            refresh = now + 12;
        }
        BlockPos column = BlockPos.containing(at.x,0,at.z);
        if (!ChunkAvailability.hasChunk(l, column)) return l.getMinBuildHeight();
        return heights.computeIfAbsent(column.asLong(), k ->
                l.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()));
    }

    void clear() {
        retry = refresh = 0;
        heights.clear();
        open.clear();
        closed.clear();
        route.clear();
        best = null;
        destination = null;
    }

    void plan(Vec3 here, FlightPose pose, Vec3 goal, long now) {
        if (now < retry || !open.isEmpty()) return;
        clear();
        destination = goal;
        end = here.add(MovementPredictor.limit(goal.subtract(here), 44));
        open.add(new Node(BlockPos.ZERO, here, pose, null, 0, here.distanceTo(end)));
        deadline = now + 48;
        probes = 0;
        replans++;
    }

    private void finish(Node node, long now) {
        for (; node != null && node.parent != null; node = node.parent) route.addFirst(node.point);
        open.clear();
        closed.clear();
        best = null;
        retry = now + (route.isEmpty() ? 10 : 4);
        deadline = now + 100;
    }

    Vec3 next(FlightEnvelope world, Vec3 here, FlightPose current, Vec3 goal, long now) {
        if (destination != null && (now >= deadline || destination.distanceToSqr(goal) > 24*24)) clear();
        // Both the work per tick and the total work of an unsuccessful search are bounded.
        for (int n=0; n<6 && !open.isEmpty(); n++) {
            Node v = open.remove();
            if (++probes > LIMIT*3 || closed.size() >= LIMIT) {
                finish(best, now);
                break;
            }
            if (closed.contains(v.cell)) continue;
            if (v.parent != null && !edge(world, v.parent.point, v.parent.parent == null ? current : v.parent.facing,
                    v.point, v.facing)) continue;
            closed.add(v.cell);
            double remaining = v.point.distanceTo(end);
            if (best == null || remaining < best.point.distanceTo(end)) best = v;
            if (remaining <= 12 && edge(world,v.point,v.facing,end,heading(v.facing,end.subtract(v.point)))) {
                route.add(end);
                finish(v, now);
                break;
            }
            for (int[] step : LINKS) {
                BlockPos cell = v.cell.offset(step[0],step[1],step[2]);
                if (closed.contains(cell) || cell.distSqr(BlockPos.ZERO) > 49) continue;
                Vec3 at = v.point.add(step[0]*GRID,step[1]*GRID,step[2]*GRID);
                double cost = v.cost + v.point.distanceTo(at) + Math.abs(step[1])*.65;
                var facing=heading(v.facing,at.subtract(v.point));
                cost+=.018*Math.abs(net.minecraft.util.Mth.wrapDegrees(facing.yaw()-v.facing.yaw()));
                open.add(new Node(cell,at,facing,v,cost,cost+1.3*at.distanceTo(end)));
            }
        }
        if (open.isEmpty() && best != null) finish(best,now);
        while (!route.isEmpty() && route.peek().distanceToSqr(here) < 2.25) route.removeFirst();
        if (route.size() > 1 && now % 4 == 0) {
            Vec3 first = route.removeFirst();
            Vec3 following=route.peek();
            if (!edge(world,here,current,following,heading(current,following.subtract(here)))) {
                route.addFirst(first);
            }
        }
        if(route.size()>1 && here.distanceToSqr(route.peek())<36) {
            var points=route.iterator();
            Vec3 first=points.next();
            Vec3 bend=first.lerp(points.next(),.36*(1-here.distanceTo(first)/6));
            if(edge(world,here,current,bend,heading(current,bend.subtract(here)))) return bend;
        }
        return route.peek();
    }

    private static boolean edge(FlightEnvelope world, Vec3 from, FlightPose a, Vec3 to, FlightPose b) {
        return world.sweep(from, a, to, b, false) && world.spanClear(from, a, to, b);
    }

    private static FlightPose heading(FlightPose p,Vec3 delta) {
        return delta.horizontalDistanceSqr()<.01 ? p : FlightPose.level(FlightController.yaw(delta));
    }

    boolean searching() { return !open.isEmpty(); }
}
