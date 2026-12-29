package com.bich.shenron.world.fracture;

import com.bich.shenron.combat.ServerWorldTasks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.EndPortalEntity;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalPlaceholderBlock;
import qouteall.imm_ptl.core.portal.nether_portal.NetherPortalEntity;

/** IP's vanilla modes affect new frames only. Restore standard frames from older saves on the server. */
final class VanillaPortalFrames {
    private VanillaPortalFrames() {}

    static void onLoad(ServerLevel level, Entity entity) {
        if (!(entity instanceof NetherPortalEntity || entity instanceof EndPortalEntity)) return;
        var portal = (Portal) entity;
        if (portal.portalTag != null || portal.getScale() != 1) return;
        // EntityJoinLevelEvent can run during chunk deserialization. Never load chunks from that callback.
        ServerWorldTasks.enqueue(level, () -> restore(level, portal, 100));
    }

    private static void restore(ServerLevel level, Portal portal, int retries) {
        if (portal.isRemoved() || !portal.isAddedToLevel() || portal.level() != level) return;
        if (portal instanceof NetherPortalEntity nether) {
            var shape = nether.blockPortalShape;
            boolean vanillaPair = level.dimension() == Level.OVERWORLD && nether.getDestDim() == Level.NETHER
                    || level.dimension() == Level.NETHER && nether.getDestDim() == Level.OVERWORLD;
            if (!vanillaPair || nether.unbreakable || shape == null || !shape.axis.isHorizontal()
                    || !shape.isRectangle() || !shape.innerAreaBox.getCenterVec().equals(nether.getOriginPos())) return;
            var size = shape.innerAreaBox.getSize();
            var axis = shape.axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            int width = axis == Direction.Axis.X ? size.getX() : size.getZ();
            if (width < 2 || width > 21 || size.getY() < 3 || size.getY() > 21) return;
            for (var pos : shape.frameAreaWithoutCorner) {
                if (!loaded(level, portal, pos, retries)) return;
                if (!level.getBlockState(pos).is(Blocks.OBSIDIAN)) return;
            }
            replace(level, portal, shape.area, shape.axis, Blocks.NETHER_PORTAL.defaultBlockState()
                    .setValue(NetherPortalBlock.AXIS, axis), retries);
        } else {
            if (level.dimension() != Level.OVERWORLD || portal.getDestDim() != Level.END
                    || portal.getWidth() != 3 || portal.getHeight() != 3 || portal.getNormal().y < .999) return;
            var center = BlockPos.containing(portal.getOriginPos());
            if (!Vec3.atCenterOf(center).equals(portal.getOriginPos())) return;
            for (var side : Direction.Plane.HORIZONTAL) for (int offset = -1; offset <= 1; offset++) {
                var pos = center.relative(side, 2).relative(side.getClockWise(), offset);
                if (!loaded(level, portal, pos, retries)) return;
                var state = level.getBlockState(pos);
                if (!state.is(Blocks.END_PORTAL_FRAME) || !state.getValue(EndPortalFrameBlock.HAS_EYE)
                        || state.getValue(EndPortalFrameBlock.FACING) != side.getOpposite()) return;
            }
            replace(level, portal, BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1)),
                    Direction.Axis.Y, Blocks.END_PORTAL.defaultBlockState(), retries);
        }
    }

    private static boolean loaded(ServerLevel level, Portal portal, BlockPos pos, int retries) {
        if (GatewayGeometry.loaded(level, pos)) return true;
        if (retries > 0) ServerWorldTasks.enqueue(level, () -> restore(level, portal, retries - 1));
        return false;
    }

    private static void replace(ServerLevel level, Portal portal, Iterable<BlockPos> area, Direction.Axis normal,
                                BlockState vanilla, int retries) {
        // Validate the whole opening first. A second Nether face can see already-restored blocks.
        for (var pos : area) {
            if (!loaded(level, portal, pos, retries)) return;
            var state = level.getBlockState(pos);
            if (state != vanilla && !(state.is(PortalPlaceholderBlock.instance)
                    && state.getValue(PortalPlaceholderBlock.AXIS) == normal)) return;
        }
        for (var pos : area) {
            if (level.getBlockState(pos) != vanilla)
                level.setBlock(pos, vanilla, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        portal.discard();
    }
}
