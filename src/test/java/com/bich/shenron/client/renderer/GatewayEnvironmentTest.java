package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayRitualTimeline;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GatewayEnvironmentTest {
    @Test
    void diskPreservesThePortalAndFadesToNaturalLighting() {
        assertEquals(0, GatewayEnvironment.falloff(0));
        assertEquals(0, GatewayEnvironment.falloff(8));
        assertEquals(.5, GatewayEnvironment.falloff(16));
        assertEquals(1, GatewayEnvironment.falloff(24));
        assertEquals(1, GatewayEnvironment.falloff(64));
        assertEquals(.5, GatewayEnvironment.falloff(96));
        assertEquals(0, GatewayEnvironment.falloff(128));
        assertEquals(0, GatewayEnvironment.falloff(160));
    }

    @Test
    void stabilizationConnectsToOpenWithoutAnExposureJump() {
        for (int duration : new int[]{360, 900}) {
            var ritual = scene(Stage.OPENING, duration, 0);
            assertEquals(0, GatewayEnvironment.envelope(ritual, 0));
            double peak=GatewayEnvironment.envelope(ritual,
                    GatewayRitualTimeline.at(duration, GatewayRitualTimeline.Phase.MANIFESTATION));
            assertTrue(peak > .95);
            assertEquals(GatewayEnvironment.OPEN_DARKNESS, GatewayEnvironment.envelope(ritual,duration),1e-9);
        }
        assertEquals(GatewayEnvironment.OPEN_DARKNESS, GatewayEnvironment.envelope(scene(Stage.OPEN, 250, 0), 0));
        assertEquals(GatewayEnvironment.OPEN_DARKNESS, GatewayEnvironment.envelope(scene(Stage.RETURN, 250, 0), 240));
    }

    @Test
    void closingAndFailedRitualFadeFromTheirPreviousExposure() {
        var closing = scene(Stage.CLOSING, GatewayRitualTimeline.CLOSE, 0);
        assertEquals(GatewayEnvironment.OPEN_DARKNESS, GatewayEnvironment.envelope(closing, 0));
        assertEquals(GatewayEnvironment.OPEN_DARKNESS*.5, GatewayEnvironment.envelope(closing, GatewayRitualTimeline.CLOSE / 2));
        assertEquals(0, GatewayEnvironment.envelope(closing, GatewayRitualTimeline.CLOSE));
        var failed = scene(Stage.FAILED, GatewayRitualTimeline.FAILURE, 620);
        assertEquals(GatewayEnvironment.envelope(scene(Stage.OPENING, 900, 0), 620),
                GatewayEnvironment.envelope(failed, 0));
        assertEquals(0, GatewayEnvironment.envelope(failed, GatewayRitualTimeline.FAILURE));
    }

    private static Scene scene(Stage stage, int duration, int marker) {
        return new Scene(stage,BlockPos.ZERO,Direction.NORTH,11,0,duration,0,8,0,false,false,marker);
    }
}
