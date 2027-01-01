package com.bich.shenron.odm;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

final class ODMAdvancedWorld {
    private static final double ROPE_SKIN = .035;

    private ODMAdvancedWorld() {}

    static ODMAdvancedPhysics.Input input(Player player, ItemStack gear, int held, int pressed,
                                           float yaw, float pitch, boolean torpedo, ODMConfig.Advanced tune) {
        AABB box = player.getBoundingBox();
        double headroom = 2;
        double clearance = 3;
        if ((held & com.bich.shenron.odm.network.ODMHookUpdatePayload.BOOST) != 0) {
            headroom = vertical(player, box, 2);
            if (tune.groundAssist()) {
                Vec3 ahead = ODMAdvancedPhysics.limit(player.getDeltaMovement().multiply(1, 0, 1), 2);
                clearance = -vertical(player, box.move(ahead), -3);
            }
        }
        Vec3 ahead = player.position().add(ODMAdvancedPhysics.limit(player.getDeltaMovement(), 1.6));
        BlockPos below = player.onGround() ? player.getOnPos() : BlockPos.containing(ahead.add(0, -.08, 0));
        double friction = 3, restitution = 0;
        if (ODMFlight.loaded(player, below)) {
            var floor = player.level().getBlockState(below);
            friction = Math.clamp((1 - floor.getBlock().getFriction()) * 7.5, .15, 5);
            if (!player.isShiftKeyDown()) restitution = floor.is(net.minecraft.world.level.block.Blocks.SLIME_BLOCK) ? .12
                    : floor.is(net.minecraft.tags.BlockTags.BEDS) ? .06 : 0;
        }
        return new ODMAdvancedPhysics.Input(held, pressed, yaw, pitch, player.getGravity(), player.onGround(),
                OdmItems.isAPG(gear.getItem()), player.isCreative(), torpedo, headroom, clearance, ODMConfig.gasRate(),
                ODMFlight.hookRange(gear), friction, restitution);
    }

    private static double vertical(Player player, AABB box, double dy) {
        return Shapes.collide(Direction.Axis.Y, box,
                player.level().getBlockCollisions(player, box.expandTowards(0, dy, 0)), dy);
    }

    static Vec3 move(Player player, Vec3 position, Vec3 requested, Vec3 velocity) {
        AABB path = player.getBoundingBox().expandTowards(requested);
        if (!areaLoaded(player, path)) return Vec3.ZERO;
        player.setDeltaMovement(velocity);
        player.move(MoverType.SELF, requested);
        return player.position().subtract(position);
    }

    /** Snapshot of nearby shapes used when replaying older predicted inputs. */
    record CollisionFrame(AABB relativeBox, AABB region, List<VoxelShape> shapes, boolean loaded,
                          float stepHeight) implements ODMAdvancedPhysics.Sweep {
        boolean covers(Vec3 position) { return loaded && contains(relativeBox.move(position)); }

        private boolean contains(AABB box) {
            return box.minX >= region.minX && box.maxX <= region.maxX && box.minY >= region.minY
                    && box.maxY <= region.maxY && box.minZ >= region.minZ && box.maxZ <= region.maxZ;
        }

        @Override public Vec3 move(Vec3 position, Vec3 request, Vec3 velocity) {
            AABB box = relativeBox.move(position);
            if (!loaded || !contains(box.expandTowards(request))) return Vec3.ZERO;
            Vec3 clipped = clip(box, request);
            boolean hitGround = request.y < 0 && clipped.y > request.y;
            boolean horizontalCollision = Math.abs(clipped.x - request.x) > 1e-6 || Math.abs(clipped.z - request.z) > 1e-6;
            if (!horizontalCollision || stepHeight <= 0 || !hitGround
                    && Shapes.collide(Direction.Axis.Y, box, shapes, -.001) == -.001) return clipped;
            double base = hitGround ? clipped.y : 0;
            AABB raised = box.move(0, base, 0);
            AABB search = raised.expandTowards(request.x, stepHeight, request.z);
            if (!contains(search)) return clipped;
            var steps = new java.util.TreeSet<Float>();
            for (VoxelShape shape : shapes) {
                if (shape.isEmpty() || !shape.bounds().intersects(search)) continue;
                for (double top : shape.getCoords(Direction.Axis.Y)) {
                    float height = (float) (top - raised.minY);
                    if (height > stepHeight) break;
                    if (height >= 0 && height != (float) clipped.y) steps.add(height);
                }
            }
            for (float step : steps) {
                Vec3 candidate = clip(raised, new Vec3(request.x, step, request.z));
                if (candidate.horizontalDistanceSqr() > clipped.horizontalDistanceSqr()) return candidate.add(0, base, 0);
            }
            return clipped;
        }

        private Vec3 clip(AABB box, Vec3 request) {
            double y = Shapes.collide(Direction.Axis.Y, box, shapes, request.y);
            box = box.move(0, y, 0);
            double x = request.x, z = request.z;
            if (Math.abs(x) < Math.abs(z)) {
                z = Shapes.collide(Direction.Axis.Z, box, shapes, z);
                x = Shapes.collide(Direction.Axis.X, box.move(0, 0, z), shapes, x);
            } else {
                x = Shapes.collide(Direction.Axis.X, box, shapes, x);
                z = Shapes.collide(Direction.Axis.Z, box.move(x, 0, 0), shapes, z);
            }
            return new Vec3(x, y, z);
        }
    }

    static CollisionFrame collisionFrame(Player player, double maxSpeed) {
        Vec3 position = player.position();
        AABB box = player.getBoundingBox();
        AABB region = box.expandTowards(ODMAdvancedPhysics.limit(player.getDeltaMovement(), maxSpeed)).inflate(1.65);
        List<VoxelShape> shapes = new ArrayList<>();
        player.level().getBlockCollisions(player, region).forEach(shapes::add);
        shapes.addAll(player.level().getEntityCollisions(player, region));
        if (player.level().getWorldBorder().isInsideCloseToBorder(player, region))
            shapes.add(player.level().getWorldBorder().getCollisionShape());
        return new CollisionFrame(box.move(position.scale(-1)), region, List.copyOf(shapes),
                areaLoaded(player, region), player.maxUpStep());
    }

    private static boolean areaLoaded(Player player, AABB box) {
        return ChunkAvailability.hasChunks(player.level(), BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    static List<Vec3> route(Player player, Vec3 anchor, Vec3 harness, List<Vec3> previous) {
        int budget = ODMConfig.wrapLimit();
        var points = new ArrayList<>(previous);
        // Remove a bend only if both the cable and a small clearance margin pass.
        for (int i = points.size() - 1; i >= 0; i--) {
            Vec3 from = i == 0 ? anchor : points.get(i - 1);
            Vec3 to = i + 1 == points.size() ? harness : points.get(i + 1);
            if (clear(player, from, to) && clear(player, from, to.add(0, -.025, 0))) points.remove(i);
        }
        for (int i = 0; i <= points.size(); i++) {
            Vec3 from = i == 0 ? anchor : points.get(i - 1);
            Vec3 to = i == points.size() ? harness : points.get(i);
            BlockHitResult hit = collision(player, from, to);
            if (hit.getType() == HitResult.Type.MISS) continue;
            if (points.size() >= budget || !ODMFlight.loaded(player, hit.getBlockPos())) return null;
            List<Vec3> detour = detour(player, from, to, hit.getBlockPos(), budget - points.size());
            if (detour.isEmpty()) return null;
            points.addAll(i, detour);
            i += detour.size();
        }
        return List.copyOf(points);
    }

    private static List<Vec3> detour(Player player, Vec3 from, Vec3 to, BlockPos block, int budget) {
        var corners = new ArrayList<Vec3>(16);
        var state = player.level().getBlockState(block);
        for (AABB shape : state.getCollisionShape(player.level(), block).toAabbs()) {
            AABB box = shape.move(block).inflate(ROPE_SKIN);
            for (int i = 0; i < 8 && corners.size() < 16; i++) {
                corners.add(new Vec3((i & 1) == 0 ? box.minX : box.maxX,
                        (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ));
            }
        }
        List<Vec3> best = List.of();
        double length = Double.POSITIVE_INFINITY;
        List<Vec3> entry = corners.stream().filter(point -> clear(player, from, point)).toList();
        List<Vec3> exit = corners.stream().filter(point -> clear(player, point, to)).toList();
        for (Vec3 first : entry) {
            double prefix = from.distanceTo(first);
            if (prefix + first.distanceTo(to) < length && exit.contains(first)) {
                length = prefix + first.distanceTo(to);
                best = List.of(first);
            }
            if (budget < 2) continue;
            for (Vec3 last : exit) {
                double candidate = prefix + first.distanceTo(last) + last.distanceTo(to);
                if (candidate < length && clear(player, first, last)) {
                    length = candidate;
                    best = List.of(first, last);
                }
            }
        }
        return best;
    }

    static boolean clear(Player player, Vec3 from, Vec3 to) {
        return collision(player, from, to).getType() == HitResult.Type.MISS;
    }

    private static BlockHitResult collision(Player player, Vec3 from, Vec3 to) {
        Vec3 inset = to.subtract(from).normalize().scale(.001);
        return ODMFlight.trace(player, from.add(inset), to.subtract(inset), ClipContext.Block.COLLIDER);
    }
}
