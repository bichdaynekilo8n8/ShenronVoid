package com.bich.shenron.reborn.monster.ai;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EternityFlightTest {
    @Test void graphUsesEachPatrolAndApproachBand() {
        var graph = new DragonFlightGraph(new Vec3(175, 65, -81), 256, null);
        assertEquals(32, graph.nodes(DragonFlightGraph.Ring.OUTER).length);
        assertEquals(24, graph.nodes(DragonFlightGraph.Ring.INNER).length);
        assertEquals(20, graph.nodes(DragonFlightGraph.Ring.HIGH).length);
        assertEquals(12, graph.attack().length);
        assertEquals(10, graph.passages().length);
        assertEquals(8, graph.landings().length);
        for (var p : graph.nodes(DragonFlightGraph.Ring.OUTER))
            assertEquals(158, p.subtract(new Vec3(175, 65, -81)).horizontalDistance(), 1e-8);
    }

    @Test void hermiteKeepsTangentAndSweepDetectsAWingObstacle() {
        var a = Vec3.ZERO;
        var b = new Vec3(12, 2, 8);
        var ta = new Vec3(10, 1, 0);
        var tb = new Vec3(6, 1, 10);
        double dt = .00001;
        assertEquals(a, DragonFlightGraph.hermite(a, b, ta, tb, 0));
        assertEquals(b, DragonFlightGraph.hermite(a, b, ta, tb, 1));
        assertTrue(DragonFlightGraph.hermite(a, b, ta, tb, dt).scale(1 / dt).distanceTo(ta) < .001);
        var wing = new AABB(12, 79, -2, 16, 83, 2);
        assertTrue(FlightEnvelope.blocks(wing, new Vec3(0, 0, 8), new AABB(13, 79, 5, 14, 82, 6)));
        assertFalse(FlightEnvelope.blocks(wing, new Vec3(0, 0, 8), new AABB(17, 79, 5, 18, 82, 6)));
        assertTrue(FlightEnvelope.blocks(wing, new Vec3(0, 0, 18), new AABB(12, 79, 13, 13, 83, 14)));
    }

    @Test void tenMinutesOfFlightPhysicsKeepStableDirectionAcrossYawWrap() {
        for (int direction : new int[]{-1, 1}) {
            Vec3 here = new Vec3(158, 103, 0);
            Vec3 v = new Vec3(0, 0, direction);
            var physics = new FlightPhysics();
            var pose = FlightPose.level(FlightController.yaw(v));
            double accumulated = 0;
            for (int tick = 0; tick < 12000; tick++) {
                double angle = Math.atan2(here.z, here.x);
                double next = angle + direction * .145;
                Vec3 goal = new Vec3(158 * Math.cos(next), 103 + Math.sin(next * 2) * 3, 158 * Math.sin(next));
                var steered = physics.advance(pose, v, goal.subtract(here), FlightController.yaw(Vec3.ZERO.subtract(here)),
                        1.25, false, false);
                v = physics.velocity;
                here = here.add(v);
                accumulated += Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(here.z, here.x) - angle));
                assertTrue(Math.abs(Mth.wrapDegrees(steered.yaw() - pose.yaw())) <= 9);
                assertEquals(direction, DragonFlightGraph.orbitDirection(here, v, direction));
                if (tick > 80) {
                    assertTrue(v.length() > .65 && v.length() < 1.65);
                    assertTrue(here.horizontalDistance() > 138 && here.horizontalDistance() < 178);
                }
                pose = steered;
            }
            assertTrue(direction * accumulated > 360 * 8);
        }
    }
}
