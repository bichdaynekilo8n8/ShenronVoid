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

    @Test void authoredProfilesKeepPulsesAndArrivalBehindServerBoundaries() {
        var abyss = ShenronPhaseProfile.ABYSSAL.cues;
        for (int tick : new int[]{80, 180, 300, 360, 384})
            assertTrue(abyss.stream().anyMatch(cue -> cue.tick() == tick && cue.burst() > 0), "abyssal pulse " + tick);
        for (int tick : new int[]{100, 110, 120, 130, 140})
            assertTrue(ShenronPhaseProfile.INVOCATION.cues.stream().anyMatch(cue -> cue.tick() == tick));
        var arrival = ShenronPhaseProfile.INVOCATION.cues.stream().filter(cue -> cue.tick() == 100).findFirst().orElseThrow();
        assertEquals(100, arrival.soundTick());
        for (int i = 0; i < 3; i++) {
            int tick = 107 + i * 26;
            assertEquals(tick, com.bich.shenron.combat.ShenronPhase5Ritual.heartbeatTick(i));
            assertEquals(tick - 2, com.bich.shenron.combat.ShenronPhase5Ritual.heartbeatCueTick(i));
            assertTrue(ShenronPhaseProfile.REBIRTH.cues.stream().anyMatch(cue -> cue.tick() == tick));
        }
        assertEquals(380, com.bich.shenron.world.altar.ShenronMusicPacket.REBIRTH_HANDOFF);
        assertEquals(900, RealityRules.RAGE_TICKS);
    }

    @Test void transitionTracksUseMonoRecordingsAndUniqueAuthoredVfx() throws IOException {
        String root = "/assets/shenronvoid/";
        try (var stream = getClass().getResourceAsStream(root + "sounds.json")) {
            assertNotNull(stream);
            var sounds = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var phase = sounds.keySet().stream().filter(id -> id.startsWith("phase.")).toList();
            assertEquals(38, phase.size());
            for (String id : phase) {
                var entry = sounds.getAsJsonObject(id).getAsJsonArray("sounds").get(0).getAsJsonObject();
                var path = entry.get("name").getAsString().replace("shenronvoid:", "");
                assertEquals(96, entry.get("attenuation_distance").getAsInt());
                try (var ogg = getClass().getResourceAsStream(root + "sounds/" + path + ".ogg")) {
                    assertNotNull(ogg, id);
                    byte[] bytes = ogg.readNBytes(64);
                    String header = new String(bytes, StandardCharsets.ISO_8859_1);
                    int index = header.indexOf("vorbis");
                    assertTrue(header.startsWith("OggS") && index >= 0, id);
                    assertEquals(1, bytes[index + 10], id);
                }
            }
        }
        try (var stream = getClass().getResourceAsStream(root + "textures/vfx/transitions/bursts.json")) {
            assertNotNull(stream);
            var particleSets = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var profile : ShenronPhaseProfile.values()) {
                for (var emitter : List.of(profile.burst, profile.mote)) {
                    var preset = particleSets.getAsJsonObject(emitter.name());
                    assertNotNull(preset, emitter.name());
                    var texture = preset.get("texture").getAsString();
                    assertNotNull(getClass().getResource(root + "textures/particle/" + texture + ".png"), texture);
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
