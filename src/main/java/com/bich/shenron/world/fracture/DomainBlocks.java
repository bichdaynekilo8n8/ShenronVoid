package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DomainBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ShenronMod.MODID);
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, ShenronMod.MODID);
    static final DeferredBlock<Block> SHELL = block("reinforced_sculk", SoundType.SCULK, -1, 2);
    static final DeferredBlock<Block> WALL = block("ruin_barrier", SoundType.STONE, -1, 0);
    public static boolean isRoot(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(GLOW.get());
    }

    static final DeferredBlock<Block> GLOW = block("resonant_sculk", SoundType.SCULK, 2, 12);
    // A plain luminous block deliberately has no catalyst listener, XP consumption or spread cursor.
    static final DeferredBlock<Block> HEART = block("sanctuary_catalyst", SoundType.SCULK, 1, 15);
    static final DeferredBlock<Block> EMBER = block("ruin_fissure", SoundType.STONE, 3, 12);

    private DomainBlocks() {}

    public static void register(IEventBus bus) {
        GENERATORS.register("sovereign_vault", () -> DomainGenerator.CODEC);
        GENERATORS.register(bus);
        BLOCKS.register(bus);
    }

    private static DeferredBlock<Block> block(String name, SoundType sound, float hardness, int light) {
        return BLOCKS.registerSimpleBlock(name, BlockBehaviour.Properties.of().sound(sound)
                .strength(hardness, hardness < 0 ? 3600000 : 9).lightLevel(s -> light).noLootTable());
    }

    static BlockState state(DomainLayout.Tile tile) {
        return switch (tile) {
            case SCULK -> Blocks.SCULK.defaultBlockState();
            case GLOW -> GLOW.get().defaultBlockState();
            case CATALYST -> HEART.get().defaultBlockState();
            case SENSOR -> Blocks.SCULK_SENSOR.defaultBlockState();
            case CALIBRATED -> Blocks.CALIBRATED_SCULK_SENSOR.defaultBlockState();
            case SHRIEKER -> Blocks.SCULK_SHRIEKER.defaultBlockState().setValue(BlockStateProperties.CAN_SUMMON, false);
            case VEIN -> Blocks.SCULK_VEIN.defaultBlockState().setValue(BlockStateProperties.DOWN, true);
            case OBSIDIAN -> Blocks.OBSIDIAN.defaultBlockState();
            case CRYING -> Blocks.CRYING_OBSIDIAN.defaultBlockState();
            case BASALT -> Blocks.BASALT.defaultBlockState();
            case BLACKSTONE -> Blocks.BLACKSTONE.defaultBlockState();
            case BRICK -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case CRACK -> Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case SOIL -> Blocks.SOUL_SOIL.defaultBlockState();
            case SAND -> Blocks.SOUL_SAND.defaultBlockState();
            case ROSE -> Blocks.WITHER_ROSE.defaultBlockState();
            case FLAME -> Blocks.SOUL_FIRE.defaultBlockState();
            case EMBER -> EMBER.get().defaultBlockState();
        };
    }
}
