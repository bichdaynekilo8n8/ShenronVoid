package com.bich.shenron.world.city;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.shattered.ShatteredChunkGenerator;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.WeakHashMap;

/** Places only original Mosslorn slices belonging to the chunk under decoration. */
public final class ShatteredCityGeneration {
    private static final Map<ServerLevel, LayoutCache> PLANS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final int MAX_REGIONS = 48;
    private static final Rotation[] ROTATIONS = {
            Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90
    };

    private ShatteredCityGeneration() { }

    public static ShatteredCityLayout.Plan plan(ServerLevel level) {
        if (!level.dimension().equals(UnknownRealm.KEY)) {
            throw new IllegalArgumentException("Mosslorn belongs to Unknown Realm");
        }
        return cache(level).center();
    }

    public static boolean hasArchipelago(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof ShatteredChunkGenerator;
    }

    public static ShatteredCityLayout.RegionPlan region(ServerLevel level, int rx, int rz) {
        return cache(level).region(rx, rz);
    }

    public static ShatteredCityLayout.IslandTile nearestTile(ServerLevel level, int x, int z) {
        return nearestTile(level, x, z, Double.NaN);
    }

    static ShatteredCityLayout.IslandTile nearestTile(ServerLevel level, int x, int z, double observerY) {
        var border = level.getWorldBorder();
        return ShatteredCityLayout.nearestTile(x, z, 4, (rx, rz) -> region(level, rx, rz),
                b -> b.minX() >= border.getMinX() && b.maxX() + 1 <= border.getMaxX()
                        && b.minZ() >= border.getMinZ() && b.maxZ() + 1 <= border.getMaxZ(), observerY);
    }

    /** Planned top block only. This does not load chunks or account for edits or legacy terrain. */
    public static OptionalInt plannedTop(ServerLevel level, int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        if (ShatteredCityLayout.centralChunk(cx, cz)) {
            var city = plan(level);
            return ShatteredCityLayout.topBlock(city.inChunk(cx, cz), city.rotation(), x, z);
        }
        var plan = region(level, ShatteredCityLayout.regionAt(x), ShatteredCityLayout.regionAt(z));
        int top = Integer.MIN_VALUE;
        for (var island : plan.at(cx, cz))
            top = Math.max(top, ShatteredCityLayout.topBlock(island.inChunk(cx, cz), island.rotation(), x, z)
                    .orElse(Integer.MIN_VALUE));
        return top == Integer.MIN_VALUE ? OptionalInt.empty() : OptionalInt.of(top);
    }

    public enum TileStatus { PLANNED, NBT_BLOCKS_FOUND, NO_MATCH_IN_LOADED_CHUNK }

    public static TileStatus tileStatus(ServerLevel level, ShatteredCityLayout.IslandTile tile) {
        var chunk = level.getChunkSource().getChunkNow(tile.cx(), tile.cz());
        if (chunk == null) return TileStatus.PLANNED;
        var rotation = ROTATIONS[tile.island().rotation()];
        for (var placement : tile.island().inChunk(tile.cx(), tile.cz())) {
            var origin = new BlockPos(placement.originX(), placement.y(), placement.originZ());
            var probes = cache(level).templates.get(level, placement.module()).probes();
            int matches = 0;
            for (var probe : probes) {
                var pos = StructureTemplate.transform(probe.pos(), Mirror.NONE, rotation, BlockPos.ZERO).offset(origin);
                if (chunk.getBlockState(pos) == probe.state().rotate(level, pos, rotation)) matches++;
            }
            if (matches > 0 && matches * 2 >= probes.size()) return TileStatus.NBT_BLOCKS_FOUND;
        }
        return TileStatus.NO_MATCH_IN_LOADED_CHUNK;
    }

    public static int layoutVersion(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof ShatteredChunkGenerator generator
                ? generator.layoutVersion() : ShatteredCityLayout.LEGACY_VERSION;
    }

    private static LayoutCache cache(ServerLevel level) {
        return PLANS.computeIfAbsent(level, world -> new LayoutCache(world.getSeed(), layoutVersion(world)));
    }

    /** The weak level key owns these bounded caches. Eviction never changes a plan. */
    private static final class LayoutCache {
        private final long seed;
        private final ShatteredCityLayout.Planner planner;
        private final TemplateCache templates = new TemplateCache();
        private ShatteredCityLayout.Plan center;
        private final LinkedHashMap<Long, ShatteredCityLayout.RegionPlan> regions = new LinkedHashMap<>(64, .75F, true);

        LayoutCache(long seed, int version) {
            this.seed = seed;
            planner = new ShatteredCityLayout.Planner(seed, this::center, version);
        }

        synchronized ShatteredCityLayout.Plan center() {
            if (center == null) center = ShatteredCityLayout.plan(seed);
            return center;
        }

        synchronized ShatteredCityLayout.RegionPlan region(int x, int z) {
            long key = (long) x << 32 | Integer.toUnsignedLong(z);
            var plan = regions.get(key);
            if (plan != null) return plan;
            plan = planner.region(x, z);
            if (regions.size() >= MAX_REGIONS) regions.pollFirstEntry();
            regions.put(key, plan);
            return plan;
        }
    }

    public static void decorate(WorldGenRegion level, ChunkPos chunk) {
        // Use the region's owning level for the per-dimension layout and template caches.
        @SuppressWarnings("deprecation")
        ServerLevel world = level.getLevel();
        if (!world.dimension().equals(UnknownRealm.KEY)) return;
        if (!chunk.equals(level.getCenter())) throw new IllegalStateException("Mosslorn decoration must target the current chunk");
        int cx = chunk.x, cz = chunk.z;
        if (ShatteredCityLayout.centralChunk(cx, cz)) {
            var plan = plan(world);
            placeSlices(level, world, cx, cz, plan.inChunk(cx, cz), plan.rotation());
            return;
        }
        var region = region(world, ShatteredCityLayout.regionAt(chunk.getMinBlockX()),
                ShatteredCityLayout.regionAt(chunk.getMinBlockZ()));
        for (var island : region.at(cx, cz)) {
            placeSlices(level, world, cx, cz, island.inChunk(cx, cz), island.rotation());
        }
    }

    private static void placeSlices(WorldGenRegion level, ServerLevel world, int cx, int cz,
                                    List<ShatteredCityLayout.Placement> placements, int rotation) {
        if (placements.isEmpty()) return;
        var clip = new BoundingBox(cx * 16, ShatteredCityLayout.MIN_Y, cz * 16,
                cx * 16 + 15, ShatteredCityLayout.MAX_Y, cz * 16 + 15);
        var settings = new StructurePlaceSettings().setRotation(ROTATIONS[rotation]).setBoundingBox(clip)
                .setIgnoreEntities(true).setKnownShape(true).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        for (var placement : placements) {
            if (placement.y() < clip.minY() || placement.maxY() > clip.maxY()
                    || placement.y() < level.getMinBuildHeight() || placement.maxY() >= level.getMaxBuildHeight())
                throw new IllegalStateException("Mosslorn template outside build range: " + placement.module().asset());
            var origin = new BlockPos(placement.originX(), placement.y(), placement.originZ());
            long seed = level.getSeed() ^ origin.asLong() ^ placement.module().district();
            var template = cache(world).templates.get(world, placement.module()).template();
            if (!template.placeInWorld(level, origin, origin, settings, RandomSource.create(ShatteredCityLayout.mix(seed)), 18)) {
                throw new IllegalStateException("Mosslorn template " + placement.module().asset() + " did not place at " + origin);
            }
        }
    }

    /** Independent asset read for validation tools. Worldgen uses the bounded cache below. */
    public static StructureTemplate readTemplate(ServerLevel level, ShatteredCityLayout.Module module) {
        return loadTemplate(level, level.getServer().getResourceManager(), module).template();
    }

    private record Probe(BlockPos pos, BlockState state) {}
    private record LoadedTemplate(StructureTemplate template, List<Probe> probes, int blockCount) {}

    private static final class TemplateCache {
        private static final int MAX_TEMPLATES = 48, MAX_BLOCKS = 128_000;
        private WeakReference<ResourceManager> owner = new WeakReference<>(null);
        private final LinkedHashMap<String, LoadedTemplate> entries = new LinkedHashMap<>(64, .75F, true);
        private int weight;

        synchronized LoadedTemplate get(ServerLevel level, ShatteredCityLayout.Module module) {
            var resources = level.getServer().getResourceManager();
            invalidateOnReload(resources);
            var loaded = entries.get(module.asset());
            if (loaded != null) return loaded;
            try {
                loaded = loadTemplate(level, resources, module);
            } catch (IllegalStateException error) {
                var reloaded = level.getServer().getResourceManager();
                if (resources == reloaded) throw error;
                invalidateOnReload(reloaded);
                loaded = loadTemplate(level, reloaded, module);
            }
            if (loaded.blockCount() <= MAX_BLOCKS) {
                while (entries.size() >= MAX_TEMPLATES || weight + loaded.blockCount() > MAX_BLOCKS)
                    weight -= entries.pollFirstEntry().getValue().blockCount();
                entries.put(module.asset(), loaded);
                weight += loaded.blockCount();
            }
            return loaded;
        }

        private void invalidateOnReload(ResourceManager resources) {
            if (owner.get() == resources) return;
            entries.clear();
            weight = 0;
            owner = new WeakReference<>(resources);
        }
    }

    private static LoadedTemplate loadTemplate(ServerLevel level, ResourceManager resources, ShatteredCityLayout.Module module) {
        var id = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "structure/mosslorn/" + module.asset() + ".nbt");
        try (var stream = resources.open(id)) {
            var tag = NbtIo.readCompressed(stream, NbtAccounter.create(64L << 20));
            if (tag.getInt("DataVersion") != SharedConstants.getCurrentVersion().getDataVersion().getVersion()) {
                throw new IllegalStateException("Mosslorn asset needs offline conversion: " + id);
            }
            var blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
            var palette = tag.getList("palette", Tag.TAG_COMPOUND);
            if (blocks.isEmpty() || palette.isEmpty()) throw new IllegalStateException("Empty Mosslorn asset: " + id);
            var registry = level.registryAccess().lookupOrThrow(Registries.BLOCK);
            var template = new StructureTemplate();
            template.load(registry, tag);
            var size = template.getSize();
            if (size.getX() != 16 || size.getZ() != 16 || size.getY() != module.high() - module.low() + 1) {
                throw new IllegalStateException("Mosslorn asset does not match its layout: " + id);
            }
            var probes = new ArrayList<Probe>(7);
            int count = Math.min(7, blocks.size());
            for (int i = 0; i < count; i++) {
                var block = blocks.getCompound((2 * i + 1) * blocks.size() / (2 * count));
                var pos = block.getList("pos", Tag.TAG_INT);
                var state = NbtUtils.readBlockState(registry, palette.getCompound(block.getInt("state")));
                if (!state.isAir()) probes.add(new Probe(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), state));
            }
            return new LoadedTemplate(template, List.copyOf(probes), blocks.size());
        } catch (IOException error) {
            throw new IllegalStateException("Could not read Mosslorn asset: " + id, error);
        }
    }
}
