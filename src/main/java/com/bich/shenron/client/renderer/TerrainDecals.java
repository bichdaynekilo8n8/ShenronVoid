package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.CosmicMesh.*;
import static com.bich.shenron.world.fracture.FractureField.floor;

final class TerrainDecals {
    private TerrainDecals() {}

    static void ground(PoseStack pose, ClientLevel level, Vec3 center, double radius, Map map, int tint) {
        if ((tint >>> 24) == 0 || radius <= .1) return;
        var out = world(pose, map);
        int minX = (int)Math.floor(center.x - radius), maxX = (int)Math.floor(center.x + radius);
        int minZ = (int)Math.floor(center.z - radius), maxZ = (int)Math.floor(center.z + radius);
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            double y = floor(level, new Vec3(x + .5, center.y + 1, z + .5), 3);
            if (!Double.isFinite(y) || Math.abs(center.y - y) > 1.1) continue;
            var block = BlockPos.containing(x + .5, y - .018, z + .5);
            var material = level.getBlockState(block);
            var shape = material.getCollisionShape(level, block);
            if (shape.isEmpty()) {
                if (!material.getFluidState().isEmpty() && map == Map.WET_STONE)
                    patch(out, center, radius, x, x + 1, z, z + 1, y + .022, tint);
                continue;
            }
            for (var box : shape.toAabbs()) {
                if (Math.abs(block.getY() + box.maxY - y) > .001) continue;
                patch(out, center, radius, x + box.minX, x + box.maxX, z + box.minZ, z + box.maxZ, y + .018, tint);
            }
        }
    }

    private static void patch(Surface out, Vec3 at, double r, double x, double a, double z, double b, double y, int tint) {
        x = Math.max(x, at.x-r); a = Math.min(a, at.x+r);
        z = Math.max(z, at.z-r); b = Math.min(b, at.z+r);
        if (a <= x || b <= z) return;
        decal(out, new Vec3(x,y,z),new Vec3(a,y,z),new Vec3(a,y,b),new Vec3(x,y,b),
                .5+(x-at.x)/(2*r),.5+(z-at.z)/(2*r),.5+(a-at.x)/(2*r),.5+(b-at.z)/(2*r),tint);
    }

    static void face(PoseStack pose, ClientLevel level, Vec3 point, Direction face, Map map, int tint) {
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var cell = BlockPos.containing(point.subtract(normal.scale(.055)));
        if (!level.hasChunkAt(cell) || !level.getBlockState(cell).isFaceSturdy(level, cell, face)) return;
        var frame = Frame.facing(normal);
        var center = Vec3.atCenterOf(cell).add(normal.scale(.513));
        decal(world(pose, map), frame.point(center,-.5,-.5,0), frame.point(center,.5,-.5,0),
                frame.point(center,.5,.5,0), frame.point(center,-.5,.5,0), 0, 0, 1, 1,tint);
    }
}