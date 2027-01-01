package com.bich.shenron.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LevelAccessor;

/** Checks chunk availability through the level's client or server implementation. */
public final class ChunkAvailability {
    private ChunkAvailability() {}

    public static boolean hasChunk(LevelAccessor level, BlockPos pos) {
        return level.hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }

    public static boolean hasChunks(LevelAccessor level, BlockPos from, BlockPos to) {
        if (to.getY() < level.getMinBuildHeight() || from.getY() >= level.getMaxBuildHeight()) {
            return false;
        }

        int minX = SectionPos.blockToSectionCoord(from.getX());
        int maxX = SectionPos.blockToSectionCoord(to.getX());
        int minZ = SectionPos.blockToSectionCoord(from.getZ());
        int maxZ = SectionPos.blockToSectionCoord(to.getZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!level.hasChunk(x, z)) return false;
            }
        }
        return true;
    }
}
