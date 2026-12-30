package com.bich.shenron.client.renderer;

import com.bich.shenron.client.renderer.ShenronCinematicVfx.Scene;
import com.bich.shenron.client.renderer.VfxTimeline.Phase;
import com.bich.shenron.combat.RealityRules;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.world.altar.CovenantTimeline;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ShenronCinematicVfxTest {
    @Test void presentationEndsOnTheExistingSceneClocks() {
        assertClock(Scene.COVENANT, CovenantTimeline.SWORD_IMPACT, CovenantTimeline.LOOK, CovenantTimeline.END);
        assertClock(Scene.SILVER, 164, 188, 200);
        assertClock(Scene.ABYSSAL, 360, 385, 400);
        assertClock(Scene.INVOCATION, 100, 126, 140);
        assertClock(Scene.REBIRTH, ShenronPhase5Rules.RELEASE, 391, ShenronPhase5Rules.DURATION);
        assertClock(Scene.RAGE, 32, 870, RealityRules.RAGE_TICKS);
        assertClock(Scene.DEATH, ShenronDeathCinematic.RELEASE, ShenronDeathCinematic.DISSOLVE,
                ShenronDeathCinematic.END + ShenronDeathCinematic.AFTERGLOW);
    }

    @Test void missedAndRepeatedSamplesCannotReplayAnEarlierCue() {
        assertFalse(ShenronCinematicVfx.currentCue(98, 99, 100));
        assertTrue(ShenronCinematicVfx.currentCue(99, 100, 100));
        assertTrue(ShenronCinematicVfx.currentCue(99, 102, 100));
        assertFalse(ShenronCinematicVfx.currentCue(-1, 103, 100));
        assertFalse(ShenronCinematicVfx.currentCue(100, 100, 100));
        assertFalse(ShenronCinematicVfx.currentCue(102, 100, 100));
    }

    @Test void spatialCuesPointToPackagedVorbisFiles() throws IOException {
        var names = List.of("covenant_fracture", "covenant_iron", "silver_bloom", "abyss_compression",
                "invocation_exhale", "sovereign_lock", "sovereign_release", "rage_overload", "death_glass",
                "death_departure", "ritual_pressure", "rage_bed");
        var root = "/assets/shenronvoid/";
        try (var input = getClass().getResourceAsStream(root + "sounds.json")) {
            assertNotNull(input);
            var sounds = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String name : names) {
                var sample = sounds.getAsJsonObject("cinematic." + name).getAsJsonArray("sounds").get(0);
                String file = sample.isJsonObject() ? sample.getAsJsonObject().get("name").getAsString() : sample.getAsString();
                assertEquals("shenronvoid:cinematic/" + name, file);
                try (var ogg = getClass().getResourceAsStream(root + "sounds/cinematic/" + name + ".ogg")) {
                    assertNotNull(ogg, name);
                    var header = new String(ogg.readNBytes(64), StandardCharsets.ISO_8859_1);
                    assertTrue(header.startsWith("OggS") && header.contains("vorbis"), name);
                }
            }
        }
    }

    private static void assertClock(Scene scene, int release, int reveal, int end) {
        assertEquals(Phase.RELEASE, scene.timeline.phase(release));
        assertEquals(Phase.IMPACT, scene.timeline.phase(release + 1));
        assertEquals(Phase.AFTERMATH, scene.timeline.phase(reveal));
        assertEquals(Phase.AFTERMATH, scene.timeline.phase(end - 1));
        assertEquals(Phase.CLEANUP, scene.timeline.phase(end));
    }
}
