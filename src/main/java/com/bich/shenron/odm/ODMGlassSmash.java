package com.bich.shenron.odm;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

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
            if (!ChunkAvailability.hasChunk(level, pos) || !level.mayInteract(player, pos)) continue;
            var state = level.getBlockState(pos);
            if ((state.is(GLASS) || state.is(PANES)) && player.gameMode.destroyBlock(pos) && ++broken >= 32) break;
        }
    }

    static void breakSwept(ServerPlayer player, Vec3 displacement, Vec3 incoming) {
        var level = player.serverLevel();
        if (incoming.lengthSqr() < .25 || displacement.lengthSqr() < .0025
                || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING) || !player.getAbilities().mayBuild
                || player.isPassenger() || player.isSpectator() || player.gameMode.isCreative()) return;
        AABB body = player.getBoundingBox();
        AABB path = body.expandTowards(displacement);
        Vec3 resolved = net.minecraft.world.entity.Entity.collideBoundingBox(player, displacement, body, level,
                level.getEntityCollisions(player, path));
        if (resolved.distanceToSqr(displacement) < 1e-10) return;
        double stop = 1;
        for (var axis : net.minecraft.core.Direction.Axis.values()) {
            double wanted = displacement.get(axis);
            if (Math.abs(wanted) > 1e-6) stop = Math.min(stop, Math.abs(resolved.get(axis) / wanted));
        }
        var center = body.getCenter();
        Vec3 stopPoint = center.add(displacement.scale(Math.min(1, stop + .015)));
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(path.minX, path.minY, path.minZ),
                BlockPos.containing(path.maxX, path.maxY, path.maxZ))) {
            if (!ChunkAvailability.hasChunk(level, pos) || !level.mayInteract(player, pos)) continue;
            var state = level.getBlockState(pos);
            if (!state.is(GLASS) && !state.is(PANES)) continue;
            for (AABB shape : state.getCollisionShape(level, pos).toAabbs()) {
                AABB expanded = shape.move(pos).inflate(body.getXsize() * .5, body.getYsize() * .5, body.getZsize() * .5);
                if (expanded.contains(center) || expanded.clip(center, stopPoint).isPresent()) {
                    player.gameMode.destroyBlock(pos);
                    break;
                }
            }
        }
    }
}
