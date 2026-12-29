package com.bich.shenron.tools;

import com.bich.shenron.ShenronMod;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

/** Offline upgrade and validation using the project's exact Minecraft registries. */
@EventBusSubscriber(modid = "shenronvoid")
public final class MosslornDataFix {
    @SubscribeEvent
    public static void started(ServerStartedEvent event) throws Exception {
        var root = System.getProperty("shenron.mosslornBuildRoot");
        if (root == null) return;
        try {
            convert(Path.of(root, "build/mosslorn/prepared"),
                    Path.of(root, "src/main/resources/data/shenronvoid/structure/mosslorn"), event.getServer().registryAccess());
        } finally {
            event.getServer().halt(false);
        }
    }

    private static void convert(Path input, Path output, HolderLookup.Provider registries) throws Exception {
        var outputStage = input.getParent().resolve("validated");
        Files.createDirectories(outputStage);
        int currentVersion = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        long blocks = 0;
        long blockEntities = 0;
        var manifest = input.getParent().resolve("layout.json");
        var modules = new ArrayList<Path>();
        try (var reader = Files.newBufferedReader(manifest)) {
            for (var module : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("modules")) {
                modules.add(input.resolve(module.getAsJsonObject().get("asset").getAsString() + ".nbt"));
            }
        }
        int loot = 0;
        int converted = 0;
        int normalizedStyles = 0;
        for (var path : modules) {
            var structure = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
            var body = structure.getList("blocks", Tag.TAG_COMPOUND);
            var entities = new ListTag();
            var entityIndices = new ArrayList<Integer>();
            for (int index = 0; index < body.size(); index++) {
                if (body.getCompound(index).contains("nbt", Tag.TAG_COMPOUND)) {
                    entities.add(body.getCompound(index));
                    entityIndices.add(index);
                }
            }
            // The vanilla structure fixer only visits block state palettes and
            // block entity payloads. Avoid copying the dense, already local positions.
            structure.put("blocks", entities);
            var fixed = DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(),
                    structure, structure.getInt("DataVersion"));
            var fixedEntities = fixed.getList("blocks", Tag.TAG_COMPOUND);
            require(fixedEntities.size() == entityIndices.size(), path, "block entity count changed");
            for (int i = 0; i < fixedEntities.size(); i++) {
                var entry = fixedEntities.getCompound(i);
                var previous = body.getCompound(entityIndices.get(i));
                var nbt = entry.getCompound("nbt");
                require(previous.getList("pos", Tag.TAG_INT).equals(entry.getList("pos", Tag.TAG_INT)),
                        path, "block entity position changed");
                require(BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(ResourceLocation.parse(nbt.getString("id"))),
                        path, "unknown block entity " + nbt.getString("id"));
                normalizedStyles += normalizeText(nbt);
                for (var item : nbt.getList("Items", Tag.TAG_COMPOUND)) {
                    normalizedStyles += validateItem(path, registries, (CompoundTag) item);
                }
                if (nbt.contains("Book", Tag.TAG_COMPOUND)) {
                    normalizedStyles += validateItem(path, registries, nbt.getCompound("Book"));
                }
                if (nbt.contains("RecordItem", Tag.TAG_COMPOUND)) {
                    normalizedStyles += validateItem(path, registries, nbt.getCompound("RecordItem"));
                }
                if (relinkLoot(path, entry.getList("pos", Tag.TAG_INT), nbt)) {
                    loot++;
                }
                previous.put("nbt", nbt);
            }
            for (Tag tag : fixed.getList("palette", Tag.TAG_COMPOUND)) {
                validateState(path, (CompoundTag) tag);
            }
            fixed.put("blocks", body);
            NbtUtils.addCurrentDataVersion(fixed);
            require(fixed.getInt("DataVersion") == currentVersion, path, "unexpected target version");
            NbtIo.writeCompressed(fixed, outputStage.resolve(path.getFileName()));
            blocks += body.size();
            blockEntities += entities.size();
            if (++converted % 400 == 0) ShenronMod.LOGGER.info("Converted {} Mosslorn modules", converted);
        }
        Files.createDirectories(output);
        for (var path : modules) {
            Files.copy(outputStage.resolve(path.getFileName()), output.resolve(path.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }
        Files.copy(manifest, output.resolve("layout.json"), StandardCopyOption.REPLACE_EXISTING);
        ShenronMod.LOGGER.info("MOSSLORN_DATAFIX_PASS version={} blocks={} block_entities={} loot_relinked={} legacy_text_normalized={}",
                currentVersion, blocks, blockEntities, loot, normalizedStyles);
    }

    private static int validateItem(Path path, HolderLookup.Provider registries, CompoundTag item) {
        if (item.isEmpty()) return 0;
        var components = item.getCompound("components");
        int updated = normalizeLiteral(components, "minecraft:custom_name") + normalizeLiteral(components, "minecraft:item_name");
        var lore = components.getList("minecraft:lore", Tag.TAG_STRING);
        for (int i = 0; i < lore.size(); i++) {
            var entry = lore.getString(i);
            var replacement = asComponent(entry);
            if (!entry.equals(replacement)) {
                lore.set(i, StringTag.valueOf(replacement));
                updated++;
            }
        }
        var pages = components.getCompound("minecraft:written_book_content").getList("pages", Tag.TAG_COMPOUND);
        for (Tag page : pages) {
            var text = (CompoundTag) page;
            updated += normalizeLiteral(text, "raw") + normalizeLiteral(text, "filtered");
        }
        ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), item)
                .getOrThrow(message -> new IllegalStateException(path + " invalid authored item: " + message));
        return updated;
    }

    private static int normalizeLiteral(CompoundTag component, String key) {
        if (!component.contains(key, Tag.TAG_STRING)) return 0;
        var value = component.getString(key);
        var replacement = asComponent(value);
        if (value.equals(replacement)) return 0;
        component.putString(key, replacement);
        return 1;
    }

    private static String asComponent(String value) {
        var trimmed = value.stripLeading();
        if (trimmed.startsWith("{") || trimmed.startsWith("[") || trimmed.startsWith("\"")) {
            try {
                JsonParser.parseString(value);
                return value;
            } catch (com.google.gson.JsonParseException ignored) {
                // A legacy literal can also start with punctuation.
            }
        }
        return new JsonPrimitive(value).toString();
    }

    // The original map uses the legacy reset color in authored books. DFU
    // preserves the JSON but 1.21.1 rejects that color in component codecs.
    private static int normalizeText(Tag tag) {
        int updated = 0;
        if (tag instanceof CompoundTag compound) {
            for (var key : compound.getAllKeys()) {
                var value = compound.get(key);
                var replacement = normalizedString(value);
                if (replacement != value) {
                    compound.put(key, replacement);
                    updated++;
                } else {
                    updated += normalizeText(value);
                }
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                var value = list.get(i);
                var replacement = normalizedString(value);
                if (replacement != value) {
                    list.set(i, replacement);
                    updated++;
                } else {
                    updated += normalizeText(value);
                }
            }
        }
        return updated;
    }

    private static Tag normalizedString(Tag value) {
        if (!(value instanceof StringTag string)) return value;
        var text = string.getAsString();
        if (!text.contains("\"reset\"") || !text.contains("\"color\"")) return value;
        var json = JsonParser.parseString(text);
        return stripResetColor(json) ? StringTag.valueOf(json.toString()) : value;
    }

    private static boolean stripResetColor(JsonElement json) {
        boolean updated = false;
        if (json.isJsonObject()) {
            var object = json.getAsJsonObject();
            var color = object.get("color");
            if (color != null && color.isJsonPrimitive() && color.getAsString().equals("reset")) {
                object.remove("color");
                updated = true;
            }
            for (var entry : object.entrySet()) updated |= stripResetColor(entry.getValue());
        } else if (json.isJsonArray()) {
            for (var element : json.getAsJsonArray()) updated |= stripResetColor(element);
        }
        return updated;
    }

    private static boolean relinkLoot(Path path, ListTag position, CompoundTag tag) {
        if (!tag.contains("LootTable", Tag.TAG_STRING)) return false;
        if (!tag.getList("Items", Tag.TAG_COMPOUND).isEmpty()) {
            tag.remove("LootTable");
            tag.remove("LootTableSeed");
            return false;
        }
        var source = tag.getString("LootTable");
        var asset = path.getFileName().toString().replace("_alt.nbt", ".nbt");
        var target = switch (source) {
            case "mosslorn:chests/crate_office" -> asset.startsWith("great-library") || asset.startsWith("west-archive") ? "archive" : "office";
            case "mosslorn:chests/crate_house", "mosslorn:chests/crate_kitchen", "mosslorn:chests/crate_fridge" -> "residential";
            case "mosslorn:chests/crate_car" -> "transit";
            case "mosslorn:chests/moss_megastructure" -> "sanctum";
            default -> "";
        };
        // Keep intact authored Items. Assign rewards to a small reproducible
        // subset of existing crates, using a denser selection for transit.
        int hash = java.util.Objects.hash(asset, position.getInt(0), position.getInt(2), position.getInt(1) / 3);
        if (!target.isEmpty() && (target.equals("sanctum") || !tag.getString("id").equals("minecraft:barrel")
                || Math.floorMod(hash ^ hash >>> 13, target.equals("transit") ? 9 : 89) == 0)) {
            tag.putString("LootTable", "shenronvoid:chests/shattered_city/" + target);
            return true;
        }
        tag.remove("LootTable");
        tag.remove("LootTableSeed");
        return false;
    }

    private static void validateState(Path path, CompoundTag tag) {
        var name = ResourceLocation.parse(tag.getString("Name"));
        var block = BuiltInRegistries.BLOCK.getOptional(name)
                .orElseThrow(() -> new IllegalStateException(path + " unknown block " + name));
        var properties = tag.getCompound("Properties");
        for (var key : properties.getAllKeys()) {
            var property = block.getStateDefinition().getProperty(key);
            require(property != null && property.getValue(properties.getString(key)).isPresent(),
                    path, "unknown property " + name + " " + key + "=" + properties.getString(key));
        }
    }

    private static void require(boolean valid, Path path, String message) {
        if (!valid) {
            throw new IllegalStateException(path + " " + message);
        }
    }
}
