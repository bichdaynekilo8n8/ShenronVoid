package com.bich.shenron.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjMeshParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VfxLibraryTest {
    private static final List<String> GROUPS = List.of("shenron", "lindver", "relic", "gateway",
            "guardian", "catastrophe", "domain");

    @Test void everyFamilyHasAPlayablePresetAndVariantsReuseLayerLayout() throws IOException {
        var catalog = catalog();
        var bases = bases(catalog);
        var families = EnumSet.noneOf(SharedVfx.Family.class);
        for (var preset : bases.values()) {
            families.add(preset.shared().library().family());
            assertTrue(preset.duration() > 0);
        }
        assertEquals(EnumSet.allOf(SharedVfx.Family.class), families);
        for (String group : GROUPS) {
            var variants = json("presets/" + group + ".json");
            assertFalse(variants.isEmpty(), group);
            for (var item : variants.entrySet()) {
                var recipe = item.getValue().getAsJsonObject();
                if (!recipe.has("base")) continue;
                var base = bases.get(ResourceLocation.parse(recipe.get("base").getAsString()));
                var resolved = VfxLibrary.variant(recipe, catalog, bases);
                var sourceLayers = base.shared().library().layers();
                var resolvedLayers = resolved.shared().library().layers();
                if (recipe.has("material")) {
                    var material = catalog.materials().get(recipe.get("material").getAsString());
                    assertEquals(sourceLayers.size(), resolvedLayers.size(), item.getKey());
                    for (int index = 0; index < sourceLayers.size(); index++) {
                        var source = sourceLayers.get(index);
                        var layer = resolvedLayers.get(index);
                        assertEquals(source.shape(), layer.shape(), item.getKey());
                        assertEquals(source.model(), layer.model(), item.getKey());
                        assertSame(source.accent() ? source.material() : material, layer.material(), item.getKey());
                    }
                } else assertSame(sourceLayers, resolvedLayers, item.getKey());
                assertEquals(catalog.palettes().get(recipe.get("palette").getAsString()),
                        resolved.shared().library().palette(), item.getKey());
            }
        }
    }

    @Test void materialsDecodeAndModelsLoadInPhoton() throws IOException {
        var catalog = catalog();
        var features = EnumSet.noneOf(VfxLibrary.Feature.class);
        for (var material : catalog.materials().values()) {
            features.addAll(material.features());
            var paths = new HashSet<ResourceLocation>();
            material.collect(paths);
            for (var path : paths) {
                try (var input = asset(path)) {
                    var image = ImageIO.read(input);
                    assertNotNull(image, path.toString());
                    assertTrue(image.getWidth() >= 32 && image.getHeight() >= 32, path.toString());
                    if (path.equals(material.map()) && material.has(VfxLibrary.Feature.FLIPBOOK))
                        assertEquals(4 * image.getHeight(), image.getWidth(), path.toString());
                }
            }
        }
        assertEquals(EnumSet.allOf(VfxLibrary.Feature.class), features);
        var models = new HashSet<ResourceLocation>();
        for (var definition : bases(catalog).values())
            for (var layer : definition.shared().library().layers())
                if (layer.model() != null) models.add(layer.model());
        for (String group : GROUPS) {
            for (var entry : json("presets/" + group + ".json").entrySet()) {
                var preset = entry.getValue().getAsJsonObject();
                if (preset.has("base")) continue;
                for (var layer : VfxLibrary.base(preset, catalog).shared().library().layers())
                    if (layer.model() != null) models.add(layer.model());
            }
        }
        assertTrue(models.size() >= 6);
        for (var model : models) {
            try (var input = asset(model)) {
                var mesh = ObjMeshParser.parse(input, true);
                assertFalse(mesh.isEmpty(), model.toString());
                if (model.getPath().equals("models/vfx/skills/flat.obj"))
                    assertEquals(2, mesh.triangleCount(), model.toString());
                else
                    assertTrue(mesh.triangleCount() >= 16, model.toString());
                for (float component : mesh.geometry())
                    assertTrue(Float.isFinite(component), model.toString());
            }
        }
    }

    @Test void rejectsInvalidWindowsAndMissingModels() throws IOException {
        var catalog = catalog();
        var tree = json("presets/shared.json");
        var energy = tree.getAsJsonObject("energy_core");
        var layer = energy.getAsJsonArray("layers").get(0).getAsJsonObject();
        layer.addProperty("until", 0);
        assertThrows(IllegalArgumentException.class, () -> VfxLibrary.base(energy, catalog));
        layer.addProperty("until", 1);
        layer.remove("model");
        assertThrows(IllegalArgumentException.class, () -> VfxLibrary.base(energy, catalog));
        assertThrows(IllegalArgumentException.class, () -> SharedVfx.Options.DEFAULT.withRadius(Double.NaN));
        assertEquals(2.5, SharedVfx.Options.DEFAULT.withRadius(2.5).withDistortion(true).radius());
    }

    @Test void allShenronCombatStagesResolveAndIdsMatchNativeSkills() throws IOException {
        var catalog = catalog();
        var presets = bases(catalog);
        for (String group : GROUPS) {
            json("presets/" + group + ".json").entrySet().forEach(entry -> {
                var data = entry.getValue().getAsJsonObject();
                if (!data.has("base")) presets.put(SharedVfx.preset(group + "/" + entry.getKey()), VfxLibrary.base(data, catalog));
            });
        }
        for (String group : GROUPS) {
            json("presets/" + group + ".json").entrySet().forEach(entry -> {
                var data = entry.getValue().getAsJsonObject();
                if (data.has("base")) presets.put(SharedVfx.preset(group + "/" + entry.getKey()),
                        VfxLibrary.variant(data, catalog, presets));
            });
        }
        var recipes = ShenronCombatVfx.parse(json("shenron_combat.json"), presets::containsKey);
        assertEquals(45, recipes.size());
        assertFalse(recipes.containsKey(37));
        var nativeSkills = com.bich.shenron.world.altar.ArenaResonanceProfile.values();
        for (int id = 1; id < 37; id++) {
            assertTrue(recipes.containsKey(id));
            assertEquals(id, com.bich.shenron.combat.ShenronCombatCue.id(nativeSkills[id - 1].name()));
        }
        for (int id = 101; id < 110; id++) assertTrue(recipes.containsKey(id));
        assertEquals(37, com.bich.shenron.combat.ShenronCombatCue.id("HEAVENLY_PUNISHMENT"));
        assertEquals(0, com.bich.shenron.combat.ShenronCombatCue.id("UNKNOWN"));
        assertEquals(0, com.bich.shenron.combat.ShenronCombatCue.id("LINDVER_ULTIMATE_LASER"));
    }

    @Test void presentationWaitsForAuthoritativeReleaseAndStopsOnCleanup() {
        var source = new net.minecraft.world.phys.Vec3(1, 40, -3);
        var stage = com.bich.shenron.combat.ShenronCombatCue.Stage.PREPARATION;
        var cue = new com.bich.shenron.combat.ShenronCombatCue(37, 42, 100, 100, stage, 800, 5, true, source);
        assertEquals(cue, com.bich.shenron.combat.ShenronCombatCue.read(cue.write()));
        assertEquals(ShenronCombatVfx.Phase.PREPARATION, ShenronCombatVfx.phase(cue, 102));
        assertEquals(ShenronCombatVfx.Phase.TELEGRAPH, ShenronCombatVfx.phase(cue, 599));
        var impact = cue.advance(com.bich.shenron.combat.ShenronCombatCue.Stage.IMPACT, 600, source);
        assertEquals(ShenronCombatVfx.Phase.IMPACT, ShenronCombatVfx.phase(impact, 600));
        assertEquals(ShenronCombatVfx.Phase.AFTERMATH, ShenronCombatVfx.phase(impact, 613));
        var cleanup = impact.advance(com.bich.shenron.combat.ShenronCombatCue.Stage.CLEANUP, 614, null);
        assertEquals(ShenronCombatVfx.Phase.CLEANUP, ShenronCombatVfx.phase(cleanup, 614));
        assertSame(cleanup, cleanup.advance(com.bich.shenron.combat.ShenronCombatCue.Stage.IMPACT, 615, source));
        assertEquals(440, com.bich.shenron.combat.CelestialRules.IMPACT);
        assertEquals(600, com.bich.shenron.combat.CelestialRules.END);
        assertEquals(96, com.bich.shenron.combat.CelestialRules.PLANET_RADIUS);
    }

    @Test void allCatastrophesUseTheirOwnValidPresets() throws IOException {
        var catalog = catalog();
        var presets = json("presets/catastrophe.json");
        int environmental = 0;
        for (var kind : com.bich.shenron.world.fracture.FracturePacket.Kind.values()) {
            if (!kind.environmental()) continue;
            environmental++;
            String preset = kind == com.bich.shenron.world.fracture.FracturePacket.Kind.RETURN
                    ? "false_victory" : kind.name().toLowerCase(java.util.Locale.ROOT);
            assertTrue(presets.has(preset), preset);
            assertFalse(VfxLibrary.base(presets.getAsJsonObject(preset), catalog)
                    .shared().library().layers().isEmpty(), preset);
        }
        assertEquals(24, environmental);
    }

    private static VfxLibrary.Catalog catalog() throws IOException {
        return VfxLibrary.catalog(json("catalog.json"));
    }

    private static HashMap<ResourceLocation, VfxDefinition> bases(VfxLibrary.Catalog catalog) throws IOException {
        var bases = new HashMap<ResourceLocation, VfxDefinition>();
        json("presets/shared.json").entrySet().forEach(entry -> bases.put(SharedVfx.id(entry.getKey()),
                VfxLibrary.base(entry.getValue().getAsJsonObject(), catalog)));
        return bases;
    }

    private static JsonObject json(String path) throws IOException {
        try (var input = asset(SharedVfx.preset("vfx/library/" + path))) {
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static InputStream asset(ResourceLocation path) {
        var input = VfxLibraryTest.class.getResourceAsStream("/assets/" + path.getNamespace() + "/" + path.getPath());
        assertNotNull(input, path.toString());
        return input;
    }
}
