package com.bich.shenron.world.shattered;

import com.bich.shenron.world.city.ShatteredCityGeneration;
import com.bich.shenron.world.city.ShatteredCityLayout;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Mosslorn templates are the only terrain source in Unknown Realm. */
public final class ShatteredChunkGenerator extends ChunkGenerator {
    // Unversioned saves predate vertical generation. New dimension JSON explicitly requests V10.
    public static final MapCodec<ShatteredChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome),
            Codec.intRange(3, ShatteredCityLayout.VERSION)
                    .optionalFieldOf("layout_version").forGetter(g -> Optional.of(g.layoutVersion()))
    ).apply(instance, (biome, savedVersion) -> new ShatteredChunkGenerator(biome,
            savedVersion.orElse(ShatteredCityLayout.LEGACY_VERSION))));
    private final Holder<Biome> biome;
    private volatile WeakReference<ServerLevel> debugLevel = new WeakReference<>(null);
    private int layoutVersion;

    public ShatteredChunkGenerator(Holder<Biome> biome) {
        this(biome, ShatteredCityLayout.VERSION);
    }

    private ShatteredChunkGenerator(Holder<Biome> biome, int layoutVersion) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
        this.layoutVersion = layoutVersion;
    }

    /** Called only while combining the saved and datapack stems, before the level exists. */
    public void restoreLayout(ShatteredChunkGenerator saved) {
        layoutVersion = saved.layoutVersion;
    }

    public int layoutVersion() { return layoutVersion; }

    @Override protected MapCodec<? extends ChunkGenerator> codec() { return CODEC; }
    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        return CompletableFuture.completedFuture(chunk);
    }
    @Override public void buildSurface(WorldGenRegion level, StructureManager structures, RandomState random, ChunkAccess chunk) { }
    @Override public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomes,
                                      StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) { }
    @Override public void spawnOriginalMobs(WorldGenRegion level) { }
    @Override public void createStructures(RegistryAccess registries, ChunkGeneratorStructureState state,
                                           StructureManager structures, ChunkAccess chunk, StructureTemplateManager templates) { }
    @Override public void createReferences(WorldGenLevel level, StructureManager structures, ChunkAccess chunk) { }
    @Override public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        if (level instanceof WorldGenRegion region) {
            // The debug view reads the layout cache for the actual level being generated.
            @SuppressWarnings("deprecation")
            ServerLevel world = region.getLevel();
            if (debugLevel.get() != world) debugLevel = new WeakReference<>(world);
            ShatteredCityGeneration.decorate(region, chunk.getPos());
        }
    }
    @Override public int getGenDepth() { return ShatteredCityLayout.BUILD_HEIGHT; }
    @Override public int getMinY() { return ShatteredCityLayout.BUILD_MIN_Y; }
    @Override public int getSeaLevel() { return ShatteredCityLayout.BUILD_MIN_Y; }
    @Override public int getSpawnHeight(LevelHeightAccessor level) { return 1; }
    // Noise is empty. Consumers of authored terrain use ShatteredCityGeneration.plannedTop.
    @Override public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) { return level.getMinBuildHeight(); }
    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(level.getMinBuildHeight(),new BlockState[0]);
    }
    @Override public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        info.add("Endless Mosslorn v" + layoutVersion() + " | planning region "
                + ShatteredCityLayout.regionAt(pos.getX()) + ", " + ShatteredCityLayout.regionAt(pos.getZ())
                + " | " + ShatteredCityLayout.REGION + " blocks");
        var level = debugLevel.get();
        if (level != null) {
            var top = ShatteredCityGeneration.plannedTop(level, pos.getX(), pos.getZ());
            info.add("Mosslorn planned column " + (top.isPresent() ? "Y " + top.getAsInt() : "empty"));
        }
    }
}
