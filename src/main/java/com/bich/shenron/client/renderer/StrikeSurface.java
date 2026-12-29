package com.bich.shenron.client.renderer;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.CombatBursts.Cue;
import static com.bich.shenron.client.renderer.CombatBursts.Cue.*;

enum StrikeSurface {
    SOIL(0xc29375, IMPACT_DUST, GROUND_DISCHARGE),
    ROCK(0xa98eaa, ROCK_FRAGMENT, BOLT_SPARKS),
    WATER(0x8ad8ff, WATER_SPLASH, STEAM_BURST),
    SAND(0xe0b288, HOT_SAND, IMPACT_DUST),
    WOOD(0xc4865b, EMBER, SCORCH_SMOKE),
    METAL(0xa6adc2, ELECTRIC_ARC, BOLT_SPARKS),
    ICE(0xceecff, ICE_SHARD, STEAM_BURST),
    MAGMA(0xff9859, MAGMA_FRAGMENT, HEAT_SMOKE),
    SOUL_SAND(0x69594b, ASH_FALL, SOUL_FLAME),
    END_STONE(0xcac28a, ROCK_CHIPS, FRACTURE_DUST),
    OBSIDIAN(0x684c7f, ROCK_CHIPS, GROUND_DISCHARGE);

    private static final TagKey<Block> HOT = surface("magma"), METALLIC = surface("metal"),
            END_ROCK = surface("end_stone"), VOLCANIC_GLASS = surface("obsidian");

    private static TagKey<Block> surface(String name) {
        return TagKey.create(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("shenronvoid","fracture_surface/"+name));
    }

    int wetColor() {
        return switch (this) {
            case WATER -> 0xbda4eb;
            case WOOD -> 0x3d2638;
            case METAL, ICE, OBSIDIAN -> 0xb286d1;
            case SOIL, SAND, SOUL_SAND -> 0x6e456a;
            case MAGMA -> 0xcb775f;
            default -> 0x9974aa;
        };
    }

    final int materialColor;
    final Cue debris;
    final Cue residue;

    StrikeSurface(int materialColor, Cue debris, Cue residue) {
        this.materialColor = materialColor;
        this.debris = debris;
        this.residue = residue;
    }

    static StrikeSurface at(Level level, Vec3 point) {
        return at(level, BlockPos.containing(point.add(0, -.04, 0)));
    }

    static StrikeSurface at(Level level, BlockPos cell) {
        if (!level.hasChunkAt(cell)) return ROCK;
        var block = level.getBlockState(cell);
        if (block.getFluidState().is(FluidTags.WATER) && block.getCollisionShape(level, cell).isEmpty()) return WATER;
        if (block.is(HOT) || block.getFluidState().is(FluidTags.LAVA)) return MAGMA;
        if (block.is(BlockTags.SOUL_SPEED_BLOCKS) || block.is(Blocks.SOUL_SAND) || block.is(Blocks.SOUL_SOIL)) return SOUL_SAND;
        if (block.is(END_ROCK)) return END_STONE;
        if (block.is(VOLCANIC_GLASS)) return OBSIDIAN;
        if (block.is(BlockTags.SAND)) return SAND;
        if (block.is(BlockTags.ICE)) return ICE;
        var sound = block.getSoundType(level, cell, null);
        if (block.is(METALLIC) || sound == SoundType.METAL || sound == SoundType.COPPER || sound == SoundType.NETHERITE_BLOCK) return METAL;
        if (sound == SoundType.WOOD || block.is(BlockTags.LOGS) || block.is(BlockTags.PLANKS)) return WOOD;
        if (sound == SoundType.GRASS || sound == SoundType.GRAVEL || sound == SoundType.MUD || sound == SoundType.ROOTED_DIRT)
            return SOIL;
        return ROCK;
    }
}