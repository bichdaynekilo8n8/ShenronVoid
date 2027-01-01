package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class VfxRegistry {
    private static Map<ResourceLocation, VfxDefinition> definitions = Map.of();

    static boolean flipbook(ResourceLocation texture) {
        String path = texture.getPath();
        return path.startsWith("textures/vfx/relic/") || switch (path) {
            case "textures/vfx/skills/lindver_seal.png", "textures/vfx/skills/lindver_veil.png",
                    "textures/vfx/skills/lindver_flare.png", "textures/vfx/skills/laser_mark.png",
                    "textures/vfx/skills/beam_contact.png",
                    "textures/vfx/skills/barrage_impact.png", "textures/vfx/skills/awakening_shock.png" -> true;
            default -> false;
        };
    }

    static VfxDefinition get(ResourceLocation id) { return definitions.get(id); }

    static List<ResourceLocation> sharedIds() {
        return definitions.entrySet().stream().filter(entry -> entry.getValue().shared() != null)
                .map(Map.Entry::getKey).sorted().toList();
    }

    static void reload(ResourceManager resources) {
        Map<ResourceLocation, VfxDefinition> next = new HashMap<>();
        var textures = new HashSet<ResourceLocation>();
        resources.listResources("vfx/effects", id -> id.getPath().endsWith(".json")).forEach((path, resource) -> {
            try (var reader = resource.openAsReader()) {
                var id = path.withPath(p -> p.substring("vfx/effects/".length(), p.length() - ".json".length()));
                var definition = parse(JsonParser.parseReader(reader).getAsJsonObject());
                if (id.equals(LindverUltimateLaserVfx.EFFECT))
                    LindverUltimateLaserVfx.validate(definition.channel());
                var paths = new HashSet<ResourceLocation>();
                if (definition.shared() != null) SharedVfxArt.textures(paths, definition.shared());
                for (var layer : definition.layers()) paths.add(layer.material().texture);
                var channel = definition.channel();
                if (channel != null) {
                    resources.getResourceOrThrow(id.withPath(channel.volume().meshPath()));
                    paths.add(id.withPath(channel.volume().texturePath()));
                    paths.addAll(List.of(channel.charge(), channel.warning(), channel.beam(), channel.contact()));
                    for (String cue : List.of(channel.ignition(), channel.loop(), channel.fire(), channel.impact()))
                        com.bich.shenron.registry.ModSounds.cinematic(cue);
                }
                for (var texture : paths) resources.getResourceOrThrow(texture);
                textures.addAll(paths);
                next.put(id, definition);
            } catch (java.io.IOException | RuntimeException failure) {
                ShenronMod.LOGGER.warn("Skipping invalid VFX definition {}", path, failure);
            }
        });
        VfxLibrary.load(resources, next, textures);
        ShenronCombatVfx.reload(resources, next);
        definitions = Map.copyOf(next);
        var manager = net.minecraft.client.Minecraft.getInstance().getTextureManager();
        textures.forEach(manager::getTexture);
    }

    static VfxDefinition parse(JsonObject json) {
        int duration = bounded(json, "duration", 1, 12000);
        int fadeIn = bounded(json, "fade_in", 0, duration);
        int fadeOut = bounded(json, "fade_out", 0, duration);
        boolean portal = json.has("portal") && json.get("portal").getAsBoolean();
        var sound = json.has("sound") ? ResourceLocation.parse(json.get("sound").getAsString()) : null;
        if (json.has("channel")) {
            var c = json.getAsJsonObject("channel");
            var timeline = new VfxTimeline(bounded(c, "telegraph", 0, duration),
                    bounded(c, "release", 0, duration), bounded(c, "interval", 1, duration),
                    bounded(c, "aftermath", 1, duration), duration);
            var channel = new VfxDefinition.Channel(timeline, texture(c, "charge"), texture(c, "warning"),
                    texture(c, "beam"), texture(c, "contact"), c.get("ignition").getAsString(),
                    c.get("loop").getAsString(), c.get("fire").getAsString(), c.get("impact").getAsString(),
                    CombatBursts.Cue.valueOf(name(c, "burst")), SkillMeshes.Asset.valueOf(name(c, "volume")));
            return new VfxDefinition(duration, fadeIn, fadeOut, portal, null, List.of(), null, channel);
        }
        if (json.has("primitive")) {
            var preset = new SharedVfx.Preset(SharedVfx.Kind.valueOf(name(json, "primitive")),
                    SharedVfx.Profile.valueOf(name(json, "profile")), size(json), vec(json, "span"),
                    json.has("terrain") && json.get("terrain").getAsBoolean());
            return new VfxDefinition(duration, fadeIn, fadeOut, portal, sound, List.of(), preset, null);
        }
        var array = json.getAsJsonArray("layers");
        if (array.isEmpty() || array.size() > 24) throw new IllegalArgumentException("layers must contain 1–24 entries");
        var layers = new ArrayList<VfxDefinition.Layer>();
        for (var element : array) {
            var layer = element.getAsJsonObject();
            int from = bounded(layer, "from", 0, duration - 1);
            int until = bounded(layer, "until", from + 1, duration);
            layers.add(new VfxDefinition.Layer(
                    VfxDefinition.Shape.valueOf(name(layer, "shape")),
                    VfxMaterialRegistry.valueOf(name(layer, "material")), vec(layer, "offset"), vec(layer, "span"),
                    size(layer), Integer.parseUnsignedInt(layer.get("argb").getAsString(), 16), from, until,
                    SkillMeshes.Priority.valueOf(name(layer, "priority"))));
        }
        return new VfxDefinition(duration, fadeIn, fadeOut, portal, sound, List.copyOf(layers), null, null);
    }

    private static ResourceLocation texture(JsonObject json, String key) {
        return ResourceLocation.parse(json.get(key).getAsString());
    }

    private static double size(JsonObject json) {
        double size = json.get("size").getAsDouble();
        if (!(size > 0 && size <= 32)) throw new IllegalArgumentException("Invalid size");
        return size;
    }

    private static String name(JsonObject json, String key) {
        return json.get(key).getAsString().toUpperCase(Locale.ROOT);
    }

    static int bounded(JsonObject json, String key, int min, int max) {
        int value = json.get(key).getAsBigDecimal().intValueExact();
        if (value < min || value > max) throw new IllegalArgumentException("Invalid " + key);
        return value;
    }

    static Vec3 vec(JsonObject json, String key) {
        if (!json.has(key)) return Vec3.ZERO;
        var array = json.getAsJsonArray(key);
        if (array.size() != 3) throw new IllegalArgumentException("Invalid " + key);
        var vec = new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
        if (!(vec.lengthSqr() <= 256 * 256)) throw new IllegalArgumentException("Invalid " + key);
        return vec;
    }

    private VfxRegistry() {}
}
