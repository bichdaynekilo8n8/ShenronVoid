package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Data loaded by VfxRegistry. Group variants share the immutable layers of their base preset. */
final class VfxLibrary {
    enum Feature { EMISSIVE, GLOWMASK, FRESNEL, DISSOLVE, SCROLL, FLOW, FLIPBOOK, SOFT, DISTORTION }
    enum Shape { SPRITE, GROUND, BEAM, TRAIL, MODEL, LINK }

    record Material(ResourceLocation map, ResourceLocation mask, ResourceLocation noise, Set<Feature> features) {
        boolean has(Feature feature) { return features.contains(feature); }

        Material withMap(ResourceLocation map) {
            if (this.map.equals(map)) return this;
            // A replacement texture may have different atlas and mask UVs.
            var compatible = EnumSet.noneOf(Feature.class);
            compatible.addAll(features);
            compatible.remove(Feature.FLIPBOOK);
            compatible.remove(Feature.GLOWMASK);
            return new Material(map, null, noise, Set.copyOf(compatible));
        }

        void collect(Set<ResourceLocation> paths) {
            paths.add(map);
            if (mask != null) paths.add(mask);
            if (noise != null) paths.add(noise);
        }
    }

    record Palette(int core, int edge) {}
    record Layer(Shape shape, Material material, ResourceLocation model, boolean accent, boolean detail, boolean critical,
                 double from, double until, double startSize, double endSize, double opacity,
                 Vec3 offset, Vec3 travel, double spin) {}
    record Effect(SharedVfx.Family family, Palette palette, List<Layer> layers, boolean critical) {
        Effect(SharedVfx.Family family, Palette palette, List<Layer> layers) {
            this(family, palette, layers, layers.stream().anyMatch(Layer::critical));
        }
    }
    record Catalog(Map<String, Material> materials, Map<String, Palette> palettes) {}

    private VfxLibrary() {}

    static void load(ResourceManager resources, Map<ResourceLocation, VfxDefinition> definitions,
                     Set<ResourceLocation> textures) {
        var path = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "vfx/library/catalog.json");
        try (var reader = resources.openAsReader(path)) {
            var catalog = catalog(JsonParser.parseReader(reader).getAsJsonObject());
            var groups = resources.listResources("vfx/library/presets",
                    id -> id.getNamespace().equals(ShenronMod.MODID) && id.getPath().endsWith(".json"));
            var bases = new HashMap<ResourceLocation, VfxDefinition>();
            var variants = new HashMap<ResourceLocation, JsonObject>();
            for (var entry : groups.entrySet()) {
                var file = entry.getKey();
                String group = file.getPath().substring("vfx/library/presets/".length(), file.getPath().length() - 5);
                try (var groupReader = entry.getValue().openAsReader()) {
                    var root = JsonParser.parseReader(groupReader).getAsJsonObject();
                    for (var item : root.entrySet()) {
                        var id = file.withPath(ignored -> group + "/" + item.getKey());
                        try {
                            var json = item.getValue().getAsJsonObject();
                            if (json.has("base")) variants.put(id, json);
                            else {
                                var definition = base(json, catalog);
                                Set<ResourceLocation> art = new java.util.HashSet<>();
                                for (var layer : definition.shared().library().layers()) {
                                    layer.material().collect(art);
                                    if (layer.model() != null) resources.getResourceOrThrow(layer.model());
                                }
                                for (var texture : art) resources.getResourceOrThrow(texture);
                                textures.addAll(art);
                                bases.put(id, definition);
                            }
                        } catch (IOException | RuntimeException failure) {
                            ShenronMod.LOGGER.warn("Skipping invalid library preset {}", id, failure);
                        }
                    }
                } catch (IOException | RuntimeException failure) {
                    ShenronMod.LOGGER.warn("Skipping invalid VFX library group {}", file, failure);
                }
            }
            bases.forEach(definitions::putIfAbsent);
            variants.forEach((id, json) -> {
                try {
                    var definition = variant(json, catalog, bases);
                    var art = new java.util.HashSet<ResourceLocation>();
                    definition.shared().library().layers().forEach(layer -> layer.material().collect(art));
                    for (var texture : art) resources.getResourceOrThrow(texture);
                    textures.addAll(art);
                    definitions.putIfAbsent(id, definition);
                } catch (IOException | RuntimeException failure) {
                    ShenronMod.LOGGER.warn("Skipping invalid library variant {}", id, failure);
                }
            });
        } catch (IOException | RuntimeException failure) {
            ShenronMod.LOGGER.warn("Could not load VFX library catalog {}", path, failure);
        }
    }

    static Catalog catalog(JsonObject root) {
        var materials = new HashMap<String, Material>();
        root.getAsJsonObject("materials").entrySet().forEach(entry -> {
            var json = entry.getValue().getAsJsonObject();
            var features = EnumSet.noneOf(Feature.class);
            for (var flag : json.getAsJsonArray("features"))
                features.add(Feature.valueOf(flag.getAsString().toUpperCase(Locale.ROOT)));
            var mask = resource(json, "mask");
            var noise = resource(json, "noise");
            if (features.contains(Feature.GLOWMASK) != (mask != null)
                    || (features.contains(Feature.FLOW) || features.contains(Feature.DISSOLVE)
                    || features.contains(Feature.DISTORTION)) && noise == null)
                throw new IllegalArgumentException("Missing material map for " + entry.getKey());
            materials.put(entry.getKey(), new Material(require(resource(json, "map"), "texture"),
                    mask, noise, Set.copyOf(features)));
        });
        var palettes = new HashMap<String, Palette>();
        root.getAsJsonObject("palettes").entrySet().forEach(entry -> {
            var json = entry.getValue().getAsJsonObject();
            palettes.put(entry.getKey(), new Palette(rgb(json, "core"), rgb(json, "edge")));
        });
        return new Catalog(Map.copyOf(materials), Map.copyOf(palettes));
    }

    static VfxDefinition base(JsonObject json, Catalog catalog) {
        var family = SharedVfx.Family.valueOf(json.get("family").getAsString().toUpperCase(Locale.ROOT));
        var layers = new ArrayList<Layer>();
        var array = json.getAsJsonArray("layers");
        if (array.isEmpty() || array.size() > 8) throw new IllegalArgumentException("Expected 1 to 8 layers");
        for (var element : array) {
            var layer = element.getAsJsonObject();
            var shape = Shape.valueOf(layer.get("shape").getAsString().toUpperCase(Locale.ROOT));
            String materialId = layer.get("material").getAsString();
            var material = require(catalog.materials.get(materialId), "material " + materialId);
            var model = resource(layer, "model");
            if ((shape == Shape.MODEL || shape == Shape.LINK) != (model != null)
                    || model != null && !model.getPath().endsWith(".obj"))
                throw new IllegalArgumentException("MODEL and LINK require an OBJ resource");
            double from = number(layer, "from", 0, 0, 1);
            double until = number(layer, "until", 1, 0, 1);
            if (until <= from) throw new IllegalArgumentException("Empty layer window");
            boolean detail = flag(layer, "detail"), critical = flag(layer, "critical");
            if (detail && critical || critical && shape == Shape.TRAIL)
                throw new IllegalArgumentException("Critical layers must stay visible at low quality");
            layers.add(new Layer(shape, material, model, flag(layer, "accent"), detail, critical, from, until,
                    number(layer, "start_size", 1, .01, 16), number(layer, "end_size", 1, .01, 16),
                    number(layer, "opacity", 1, 0, 1), VfxRegistry.vec(layer, "offset"),
                    VfxRegistry.vec(layer, "travel"), number(layer, "spin", 0, -16, 16)));
        }
        var effect = new Effect(family, require(catalog.palettes.get(json.get("palette").getAsString()), "palette"),
                List.copyOf(layers));
        var recipe = new SharedVfx.Preset(SharedVfx.Kind.LIBRARY, SharedVfx.Profile.SILVER,
                number(json, "radius", 1, .01, 32), VfxRegistry.vec(json, "span"), false, effect);
        return definition(json, recipe);
    }

    static VfxDefinition variant(JsonObject json, Catalog catalog, Map<ResourceLocation, VfxDefinition> bases) {
        var base = require(bases.get(ResourceLocation.parse(json.get("base").getAsString())), "base preset");
        var preset = base.shared();
        var effect = preset.library();
        var palette = json.has("palette") ? require(catalog.palettes.get(json.get("palette").getAsString()), "palette")
                : effect.palette();
        var layers = effect.layers();
        if (json.has("material")) {
            var material = require(catalog.materials.get(json.get("material").getAsString()), "variant material");
            layers = layers.stream().map(layer -> layer.accent ? layer
                    : new Layer(layer.shape, material, layer.model, false, layer.detail, layer.critical, layer.from, layer.until,
                            layer.startSize, layer.endSize, layer.opacity, layer.offset, layer.travel, layer.spin)).toList();
        }
        var variant = new SharedVfx.Preset(preset.kind(), preset.profile(),
                number(json, "radius", preset.size(), .01, 32), preset.span(), false,
                new Effect(effect.family(), palette, layers));
        return new VfxDefinition(base.duration(), base.fadeIn(), base.fadeOut(), false, null, List.of(), variant, null);
    }

    private static VfxDefinition definition(JsonObject json, SharedVfx.Preset preset) {
        int duration = VfxRegistry.bounded(json, "duration", 1, 12000);
        return new VfxDefinition(duration, VfxRegistry.bounded(json, "fade_in", 0, duration),
                VfxRegistry.bounded(json, "fade_out", 0, duration), false, null, List.of(), preset, null);
    }

    private static int rgb(JsonObject json, String key) {
        var value = json.get(key).getAsString();
        if (!value.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Expected RRGGBB for " + key);
        return Integer.parseInt(value, 16);
    }

    private static ResourceLocation resource(JsonObject json, String key) {
        return json.has(key) ? ResourceLocation.parse(json.get(key).getAsString()) : null;
    }

    private static double number(JsonObject json, String key, double fallback, double min, double max) {
        double value = json.has(key) ? json.get(key).getAsDouble() : fallback;
        if (!(value >= min && value <= max)) throw new IllegalArgumentException("Invalid " + key);
        return value;
    }

    private static boolean flag(JsonObject json, String key) { return json.has(key) && json.get(key).getAsBoolean(); }

    private static <T> T require(T value, String name) {
        if (value == null) throw new IllegalArgumentException("Unknown or missing " + name);
        return value;
    }
}
