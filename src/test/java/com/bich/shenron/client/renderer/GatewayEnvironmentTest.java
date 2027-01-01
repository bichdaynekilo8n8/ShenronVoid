package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayRitualTimeline;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GatewayEnvironmentTest {
    @Test
    void diskPreservesThePortalAndFadesToNaturalLighting() {
        assertEquals(0, GatewayEnvironment.falloff(0));
        assertEquals(0, GatewayEnvironment.falloff(6));
        assertEquals(.5, GatewayEnvironment.falloff(11));
        assertEquals(1, GatewayEnvironment.falloff(16));
        assertEquals(1, GatewayEnvironment.falloff(64));
        assertEquals(.5, GatewayEnvironment.falloff(96));
        assertEquals(0, GatewayEnvironment.falloff(128));
        assertEquals(0, GatewayEnvironment.falloff(160));
    }

    @Test
    void stabilizationConnectsToOpenWithoutAnExposureJump() {
        for (int duration : new int[]{300, 720, 1500}) {
            var ritual = scene(Stage.OPENING, duration, 0);
            double previous = 0;
            for (int tick = 0; tick <= duration; tick++) {
                double strength = GatewayEnvironment.envelope(ritual, tick);
                assertTrue(strength + 1e-9 >= previous);
                previous = strength;
            }
            assertEquals(1, previous, 1e-9);
            assertEquals(1, GatewayEnvironment.envelope(ritual,
                    GatewayRitualTimeline.at(duration, GatewayRitualTimeline.Phase.STABILIZATION)), 1e-9);
        }
        assertEquals(1, GatewayEnvironment.envelope(scene(Stage.OPEN, 250, 0), 0));
        assertEquals(1, GatewayEnvironment.envelope(scene(Stage.RETURN, 250, 0), 240));
        assertEquals(0, GatewayEnvironment.envelope(scene(Stage.CLOSE_PREVIEW, 240, 0), 0));
    }

    @Test
    void closingAndFailedRitualFadeFromTheirPreviousExposure() {
        var closing = scene(Stage.CLOSING, GatewayRitualTimeline.CLOSE, 0);
        assertEquals(1, GatewayEnvironment.envelope(closing, 0));
        assertEquals(.5, GatewayEnvironment.envelope(closing, GatewayRitualTimeline.CLOSE / 2));
        assertEquals(0, GatewayEnvironment.envelope(closing, GatewayRitualTimeline.CLOSE));
        var failed = scene(Stage.FAILED, GatewayRitualTimeline.FAILURE, 620);
        assertEquals(GatewayEnvironment.envelope(scene(Stage.OPENING, 1500, 0), 620),
                GatewayEnvironment.envelope(failed, 0));
        assertEquals(0, GatewayEnvironment.envelope(failed, GatewayRitualTimeline.FAILURE));
    }

    private static Scene scene(Stage stage, int duration, int marker) {
        return new Scene(stage, BlockPos.ZERO, BlockPos.ZERO, Direction.NORTH, 0,
                duration, List.of(), marker, false);
    }
}
