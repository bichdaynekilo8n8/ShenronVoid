package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.LindverUltimateLaserRules;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static com.bich.shenron.client.renderer.VfxTimeline.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class VfxContractTest {
    private static JsonObject json(String path) throws IOException {
        try (var stream = VfxContractTest.class.getResourceAsStream("/assets/shenronvoid/" + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static VfxDefinition sample() throws IOException {
        return VfxRegistry.parse(json("vfx/effects/lindver_ultimate.json"));
    }

    @Test void matchesServerClockAndPulseBoundaries() throws IOException {
        var timeline = sample().channel().timeline();
        LindverUltimateLaserVfx.validate(sample().channel());
        assertEquals(LindverUltimateLaserRules.TOTAL_TICKS, timeline.duration());
        assertEquals(LindverUltimateLaserRules.CHARGE_TICKS, timeline.release());
        assertEquals(PREPARATION, timeline.phase(0));
        assertEquals(TELEGRAPH, timeline.phase(99));
        assertEquals(RELEASE, timeline.phase(100));
        assertEquals(IMPACT, timeline.phase(150));
        assertEquals(AFTERMATH, timeline.phase(151));
        assertEquals(CLEANUP, timeline.phase(160));
        for (int age = -2; age <= 162; age++)
            assertEquals(LindverUltimateLaserRules.pulse(age), timeline.pulse(age), "tick " + age);
    }

    @Test void skipsPastFrozenAndReorderedEvents() {
        var timeline = new VfxTimeline(6, 100, 10, 151, 160);
        assertFalse(timeline.releaseEdge(-1, 110, false, true));
        assertFalse(timeline.releaseEdge(99, 100, false, false));
        assertTrue(timeline.releaseEdge(100, 100, false, true));
        assertTrue(timeline.releaseEdge(103, 104, false, true));
        assertFalse(timeline.releaseEdge(104, 105, true, true));
        assertFalse(timeline.releaseEdge(105, 104, false, true));
        assertFalse(timeline.releaseEdge(150, 151, false, true));
        assertFalse(VfxTimeline.fresh(-1, 110));
        assertFalse(VfxTimeline.fresh(110, 110));
        assertFalse(VfxTimeline.fresh(111, 110));
        assertFalse(VfxTimeline.fresh(99, 110));
        assertTrue(VfxTimeline.fresh(109, 110));
        assertThrows(IllegalArgumentException.class, () -> new VfxTimeline(10, 5, 0, 11, 20));
    }

    @Test void seedIsStableAndScopedToCast() {
        var owner = new UUID(123, 456);
        var first = new VfxDirector.Key(SharedVfx.id("beam"), owner, 200);
        assertEquals(SharedVfx.seed(first), SharedVfx.seed(new VfxDirector.Key(SharedVfx.id("beam"), owner, 200)));
        assertNotEquals(SharedVfx.seed(first), SharedVfx.seed(new VfxDirector.Key(first.effect(), owner, 201)));
        assertNotEquals(SharedVfx.seed(first), SharedVfx.seed(new VfxDirector.Key(first.effect(), new UUID(123, 457), 200)));
    }

    @Test void sampleTexturesMeshAndSoundsArePackaged() throws IOException {
        var c = sample().channel();
        for (var id : List.of(c.charge(), c.warning(), c.beam(), c.contact()))
            exists("/assets/" + id.getNamespace() + "/" + id.getPath());
        exists("/assets/shenronvoid/models/vfx/skills/column_box.obj");
        var sounds = json("sounds.json");
        for (String cue : List.of(c.ignition(), c.fire(), c.loop(), c.impact())) {
            assertTrue(sounds.has(cue), cue);
            for (var audio : sounds.getAsJsonObject(cue).getAsJsonArray("sounds")) {
                String path = audio.isJsonPrimitive() ? audio.getAsString() : audio.getAsJsonObject().get("name").getAsString();
                exists("/assets/" + path.replace(":", "/sounds/") + ".ogg");
            }
        }
    }

    @Test void everySkillHasAMeshAndTexture() throws IOException {
        for (var asset : SkillMeshes.Asset.values()) {
            exists("/assets/shenronvoid/" + asset.meshPath());
            exists("/assets/shenronvoid/" + asset.texturePath());
        }
    }

    @Test void relicAndGatewayUseTheSpiritResources() throws IOException {
        for (String map : List.of("aether_atlas", "well", "veil", "relic_glow", "relic_seal", "relic_wisps"))
            exists("/assets/shenronvoid/textures/vfx/spirit/" + map + ".png");
        var sounds = json("sounds.json");
        for (String cue : sounds.keySet()) {
            if (!cue.startsWith("relic.") && !cue.startsWith("gateway.")) continue;
            for (var audio : sounds.getAsJsonObject(cue).getAsJsonArray("sounds")) {
                String resource = audio.getAsJsonObject().get("name").getAsString();
                assertTrue(resource.startsWith("shenronvoid:spirit/"), cue);
                exists("/assets/" + resource.replace(":", "/sounds/") + ".ogg");
            }
        }
    }

    @Test void resourcePacksCannotShiftServerPulses() throws IOException {
        var altered = json("vfx/effects/lindver_ultimate.json");
        altered.getAsJsonObject("channel").addProperty("interval", 9);
        var channel = VfxRegistry.parse(altered).channel();
        assertThrows(IllegalArgumentException.class, () -> LindverUltimateLaserVfx.validate(channel));
    }

    @Test void everyEffectParsesAndResolvesItsArt() throws Exception {
        var directory = java.nio.file.Path.of(getClass().getResource("/assets/shenronvoid/vfx/effects").toURI());
        var textures = new java.util.HashSet<net.minecraft.resources.ResourceLocation>();
        try (var files = java.nio.file.Files.walk(directory)) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var definition = VfxRegistry.parse(JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject());
                if (definition.shared() != null) SharedVfxArt.textures(textures, definition.shared());
                for (var layer : definition.layers()) textures.add(layer.material().texture);
            }
        }
        assertFalse(textures.isEmpty());
        for (var path : textures)
            if (path.getNamespace().equals("shenronvoid")) exists("/assets/shenronvoid/" + path.getPath());
    }

    @Test void bakedModelsContainRenderableFaces() throws IOException {
        var paths = new java.util.HashSet<String>(List.of("models/vfx/skills/lunar_limb.obj",
                "models/vfx/skills/basalt_chip.obj"));
        for (var asset : SkillMeshes.Asset.values()) paths.add(asset.meshPath());
        for (var path : paths) {
            try (var stream = getClass().getResourceAsStream("/assets/shenronvoid/" + path)) {
                assertNotNull(stream, path);
                var mesh = SovereignAssetRenderer.readMesh(new InputStreamReader(stream, StandardCharsets.UTF_8));
                assertFalse(mesh.triangles().isEmpty(), path);
                assertEquals(0, mesh.triangles().size() % 3, path);
            }
        }
    }

    private static void exists(String path) throws IOException {
        try (var stream = VfxContractTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            assertTrue(stream.read() >= 0, path);
        }
    }
}
