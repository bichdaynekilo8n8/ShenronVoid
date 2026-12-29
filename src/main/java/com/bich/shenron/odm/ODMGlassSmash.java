package com.bich.shenron.odm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;

final class ODMGlassSmash {
    private static final TagKey<Block> GLASS = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:glass_blocks"));
    private static final TagKey<Block> PANES = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:glass_panes"));

    private ODMGlassSmash() {}

    static void breakInPath(ServerPlayer player, Vec3 velocity) {
        var level = player.serverLevel();
        if (velocity.lengthSqr() < 0.25 || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                || !player.getAbilities().mayBuild || player.isPassenger() || player.isSpectator() || player.gameMode.isCreative()) return;
        var box = player.getBoundingBox().expandTowards(velocity).inflate(0.15);
        int broken = 0;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (!level.hasChunkAt(pos) || !level.mayInteract(player, pos)) continue;
            var state = level.getBlockState(pos);
            if ((state.is(GLASS) || state.is(PANES)) && player.gameMode.destroyBlock(pos) && ++broken >= 32) break;
        }
    }
}
