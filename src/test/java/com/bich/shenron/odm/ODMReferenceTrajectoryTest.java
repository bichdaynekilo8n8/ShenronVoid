package com.bich.shenron.odm;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;
import static org.junit.jupiter.api.Assertions.*;

class ODMReferenceTrajectoryTest {
    private static final ODMConfig.Tuning DEFAULTS = new ODMConfig.Tuning(2000, 10, 1, 3, .12, 2.4,
            1.5, 1.8, .08, 1, .05, 1, 2.5, .0588, .0125, 4500);

    @Test void reproducesMeasuredReferenceFrames() throws Exception {
        int frames = 0;
        try (var reader = new BufferedReader(new InputStreamReader(requireTrace(), StandardCharsets.UTF_8))) {
            Vec3 position = Vec3.ZERO, velocity = Vec3.ZERO;
            int gas = 0;
            var state = ODMFlightPhysics.State.EMPTY;
            for (String row : reader.lines().filter(line -> !line.startsWith("#")).toList()) {
                double[] expected = Arrays.stream(row.split(",")).mapToDouble(Double::parseDouble).toArray();
                int scenario = (int) expected[0], tick = (int) expected[1];
                if (tick == 0) {
                    position = new Vec3(0, 5, 0);
                    velocity = Vec3.ZERO;
                    state = ODMFlightPhysics.State.EMPTY;
                    gas = 50;
                }
                int held = switch (scenario) {
                    case 2 -> BOOST | CLIMB;
                    case 3 -> 0;
                    case 4 -> BOOST | ORBIT_LEFT;
                    case 5 -> BOOST | (tick < 8 ? ORBIT_RIGHT : ORBIT_LEFT);
                    default -> BOOST;
                };
                Vec3 left = new Vec3(0, scenario == 3 ? 12 : 1, 8);
                Vec3 right = scenario == 5 && tick >= 2 && tick < 8 ? new Vec3(10, 13, 11) : null;
                var input = new ODMFlightPhysics.Input(held, 0, 0, 0, false, scenario == 0, true, false, false);
                var result = ODMFlightPhysics.step(state, position, velocity, left, right, input, gas, DEFAULTS);
                state = result.state();
                Vec3 next = result.velocity(), momentum = state.momentum();
                gas -= result.gasUsed();
                double[] actual = {scenario, tick, position.x, position.y, position.z, next.x, next.y, next.z,
                        state.boost(), state.ropeLength(), momentum.x, momentum.y, momentum.z, gas};
                assertArrayEquals(expected, actual, 1e-9, "scenario " + scenario + ", tick " + tick);
                position = position.add(next);
                velocity = new Vec3(next.x * .91F, (next.y - .08) * .98F, next.z * .91F);
                frames++;
            }
        }
        assertEquals(72, frames);
    }

    @Test void releaseCoastFadesToZeroAt4500Milliseconds() {
        Vec3 momentum = new Vec3(2.4, .8, -1.9);
        Vec3 velocity = new Vec3(.5, -.2, .25);
        var input = new ODMFlightPhysics.Input(0, 0, 0, 0, false, false, true, false, false);
        var state = new ODMFlightPhysics.State(.8, 0, 18, momentum, 0, new Vec3(9, 5, 3), 10, 8, false);
        for (int tick = 0; tick <= 90; tick++) {
            var result = ODMFlightPhysics.step(state, Vec3.ZERO, velocity, null, null, input, 12, DEFAULTS);
            double scale = (4500 - tick * 50) / 225000.0;
            assertEquals(velocity.x + momentum.x * scale, result.velocity().x, 1e-12);
            assertEquals(velocity.y, result.velocity().y, 1e-12);
            assertEquals(velocity.z + momentum.z * scale, result.velocity().z, 1e-12);
            assertEquals(0, result.gasUsed());
            state = result.state();
        }
        assertFalse(state.coasting(DEFAULTS));
    }

    private static InputStream requireTrace() {
        InputStream trace = ODMReferenceTrajectoryTest.class.getResourceAsStream("/odm/danny-2.4.1-ground-rope.csv");
        assertNotNull(trace);
        return trace;
    }
}
