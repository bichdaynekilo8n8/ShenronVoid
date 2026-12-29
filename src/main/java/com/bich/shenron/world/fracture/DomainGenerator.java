package com.bich.shenron.world.fracture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.WorldGenRegion;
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
import net.minecraft.world.level.block.Blocks;
import java.util.List;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/** Generates only the indestructible structure in the current protochunk. */
final class DomainGenerator extends ChunkGenerator {
    static final MapCodec<DomainGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome),
            Codec.BOOL.fieldOf("ruin").forGetter(g -> g.ruin)
    ).apply(instance, DomainGenerator::new));
    private final Holder<Biome> biome;
    private final boolean ruin;
    DomainGenerator(Holder<Biome> biome, boolean ruin) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
        this.ruin = ruin;
    }

    @Override protected MapCodec<? extends ChunkGenerator> codec() { return CODEC; }

    static BlockState structure(DomainLayout layout,int y,int roof) {
        return y >= layout.thickness() && y < roof ? Blocks.AIR.defaultBlockState()
                : (layout.ruin() ? DomainBlocks.WALL : DomainBlocks.SHELL).get().defaultBlockState();
    }

    private BlockState shell() {
        return (ruin ? DomainBlocks.WALL : DomainBlocks.SHELL).get().defaultBlockState();
    }

    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
                                                                  StructureManager structures, ChunkAccess chunk) {
        var pos = chunk.getPos();
        var layout = DomainLayout.at(ruin, pos.getMinBlockX(), pos.getMinBlockZ());
        if (layout == null) return CompletableFuture.completedFuture(chunk);
        var cursor = new BlockPos.MutableBlockPos();
        var state = shell();
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                double d = Math.hypot(x + .5 - layout.x(), z + .5 - layout.z());
                if (d > layout.radius()) continue;
                int roof = layout.roof(d), high = layout.outerRoof(d);
                // Fill the floor and roof directly, skipping the hollow interior.
                int first = d > layout.inner() ? -layout.thickness() : roof;
                for (int y = first; y < high; y++)
                    chunk.setBlockState(cursor.set(x, DomainLayout.FLOOR + y, z), state, false);
                if (first >= 0) for (int y = -layout.thickness(); y < 0; y++)
                    chunk.setBlockState(cursor.set(x, DomainLayout.FLOOR + y, z), state, false);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override public void buildSurface(WorldGenRegion level, StructureManager structures, RandomState random, ChunkAccess chunk) { }
    @Override public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomes,
                                      StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) { }
    @Override public void spawnOriginalMobs(WorldGenRegion level) { }
    @Override public void createStructures(RegistryAccess registries, ChunkGeneratorStructureState state,
                                           StructureManager structures, ChunkAccess chunk, StructureTemplateManager templates) { }
    @Override public void createReferences(WorldGenLevel level, StructureManager structures, ChunkAccess chunk) { }
    @Override public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}
    @Override public int getGenDepth() { return 256; }
    @Override public int getMinY() { return 0; }
    @Override public int getSeaLevel() { return 0; }
    @Override public int getSpawnHeight(LevelHeightAccessor level) { return DomainLayout.FLOOR; }
    @Override public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        var layout = DomainLayout.at(ruin, x, z);
        if (layout == null) return 0;
        double d = Math.hypot(x + .5 - layout.x(), z + .5 - layout.z());
        return d > layout.radius() ? 0 : DomainLayout.FLOOR + layout.outerRoof(d);
    }
    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        var layout = DomainLayout.at(ruin, x, z);
        int high = getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random);
        if (high == 0) return new NoiseColumn(0, new BlockState[0]);
        int low = DomainLayout.FLOOR - layout.thickness();
        var states = new BlockState[high - low];
        Arrays.fill(states, shell());
        if (Math.hypot(x + .5 - layout.x(), z + .5 - layout.z()) <= layout.inner())
            Arrays.fill(states, layout.thickness(), layout.thickness() +
                    layout.roof(Math.hypot(x + .5 - layout.x(), z + .5 - layout.z())), Blocks.AIR.defaultBlockState());
        return new NoiseColumn(low, states);
    }
    @Override public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        var layout = DomainLayout.at(ruin, pos.getX(), pos.getZ());
        if (layout != null) info.add("Sovereign vault " + layout.slot() + "  R=" + layout.radius() + " H=" + layout.height());
    }
}
