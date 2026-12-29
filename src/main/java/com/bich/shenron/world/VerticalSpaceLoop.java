package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.city.ShatteredCityLayout;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.List;
import java.util.WeakHashMap;

/** Server-owned, same-dimension vertical translation for the root of a riding tree. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class VerticalSpaceLoop {
    public static final double BOTTOM = ShatteredCityLayout.BUILD_MIN_Y;
    public static final double TOP = ShatteredCityLayout.MAX_Y;
    public static final double SPAN = TOP - BOTTOM;
    private static final String SAVED_MOTION = "ShenronVoidVerticalLoopMotion";
    private static final WeakHashMap<Entity, WrapState> STATES = new WeakHashMap<>();

    private record WrapState(long lastWrap, boolean upperPending) { }

    private VerticalSpaceLoop() { }

    public interface Connection {
        boolean waitingForTeleport();
        void sendVerticalWrap(double y, Entity root);
    }

    public static boolean supported(Entity entity) {
        return entity instanceof Player
                || entity instanceof VehicleEntity || entity instanceof ItemEntity
                || (entity instanceof LivingEntity && !(entity instanceof ArmorStand stand && stand.isMarker())
                    && !(entity instanceof ShenronBossEntity) && !(entity instanceof LindverEntity));
    }

    @SubscribeEvent
    public static void afterEntityTick(EntityTickEvent.Post event) {
        var entity = event.getEntity();
        if (!entity.level().isClientSide() && entity.level().dimension().equals(UnknownRealm.KEY)) {
            afterMovement(entity, entity.yo);
        }
    }

    /** Called after vanilla accepts a player/controlled vehicle move, or after entity physics. */
    public static void afterMovement(Entity entity, double previousY) {
        wrap(entity, previousY, false);
    }

    private static void wrap(Entity root, double previousY, boolean login) {
        if (!(root.level() instanceof ServerLevel level) || !level.dimension().equals(UnknownRealm.KEY)
                || root.isPassenger() || !root.isAlive() || !supported(root)) {
            return;
        }
        double y = root.getY();
        if (!Double.isFinite(y)) return;
        var state = STATES.get(root);
        long tick = level.getServer().getTickCount();
        boolean down = y < BOTTOM;
        boolean up = y > TOP && (login || previousY <= TOP || (state != null && state.upperPending));
        long lastWrap = state == null ? Long.MIN_VALUE : state.lastWrap;
        if (!down && !up) {
            if (state != null && state.upperPending) STATES.put(root, new WrapState(lastWrap, false));
            return;
        }
        if (!login && lastWrap == tick) {
            if (up) STATES.put(root, new WrapState(lastWrap, true));
            return;
        }

        var group = root.getSelfAndPassengers().toList();
        if (!login && group.stream().anyMatch(entity -> unavailable(entity, tick))) {
            STATES.put(root, new WrapState(lastWrap, up));
            return;
        }
        for (var entity : group) {
            if (!chunksReady(level, entity, entity.getBoundingBox(), login)) {
                STATES.put(root, new WrapState(lastWrap, up));
                return;
            }
        }
        double destination = destination(level, root, group, wrappedY(y), down);
        if (!Double.isFinite(destination)) {
            STATES.put(root, new WrapState(lastWrap, up));
            return;
        }

        double offset = destination - y;
        for (var entity : group) {
            STATES.put(entity, new WrapState(tick, false));
            double targetY = entity.getY() + offset;
            entity.setOnGround(false);
            if (entity instanceof ServerPlayer player) {
                connection(player).sendVerticalWrap(targetY, root);
                level.getChunkSource().move(player);
            } else {
                entity.setPos(entity.getX(), targetY, entity.getZ());
                entity.setOldPosAndRot();
            }
            if (!login) VerticalLoopObserverPacket.send(level, entity, offset);
        }
    }

    private static boolean unavailable(Entity entity, long tick) {
        var state = STATES.get(entity);
        return (state != null && state.lastWrap == tick)
                || (entity instanceof ServerPlayer player && connection(player).waitingForTeleport());
    }

    static double wrappedY(double y) {
        double offset = (y - BOTTOM) % SPAN;
        return BOTTOM + (offset < 0 ? offset + SPAN : offset);
    }

    private static double destination(ServerLevel level, Entity root, List<Entity> group, double target, boolean down) {
        double current = root.getY();
        double entry = down ? TOP : BOTTOM;
        // Resolve the remainder as a vertical sweep when the seam itself is open.
        if (clear(level, group, entry - current)) {
            double remaining = target - entry;
            for (var entity : group) {
                var box = entity.getBoundingBox().move(0, entry - current, 0);
                remaining = Shapes.collide(Direction.Axis.Y, box,
                        level.getBlockCollisions(entity, box.expandTowards(0, remaining, 0)), remaining);
            }
            double result = entry + remaining;
            if (clear(level, group, result - current)) return result;
        }
        if (clear(level, group, target - current)) return target;
        // A solid seam can only be bypassed via a safe Y in the same column.
        int direction = down ? -1 : 1;
        for (int distance = 1; distance <= SPAN; distance++) {
            double along = target + direction * distance;
            if (inside(along) && clear(level, group, along - current)) return along;
            double against = target - direction * distance;
            if (inside(against) && clear(level, group, against - current)) return against;
        }
        return Double.NaN;
    }

    private static boolean inside(double y) {
        return y >= BOTTOM && y <= TOP;
    }

    private static boolean clear(ServerLevel level, List<Entity> group, double offset) {
        for (var entity : group) {
            var box = entity.getBoundingBox().move(0, offset, 0);
            if (!level.getWorldBorder().isWithinBounds(box) || !level.noBlockCollision(entity, box)) return false;
        }
        return true;
    }

    private static boolean chunksReady(ServerLevel level, Entity entity, AABB box, boolean login) {
        var halo = box.inflate(1, 0, 1);
        var chunks = level.getChunkSource();
        boolean ready = true;
        for (int cx = floorChunk(halo.minX); cx <= floorChunk(halo.maxX); cx++) {
            for (int cz = floorChunk(halo.minZ); cz <= floorChunk(halo.maxZ); cz++) {
                if (chunks.getChunkNow(cx, cz) != null) continue;
                if (login) {
                    level.getChunk(cx, cz);
                } else {
                    chunks.addRegionTicket(TicketType.POST_TELEPORT, new ChunkPos(cx, cz), 1, entity.getId());
                    ready = false;
                }
            }
        }
        return ready;
    }

    private static int floorChunk(double coordinate) {
        return net.minecraft.util.Mth.floor(coordinate) >> 4;
    }

    private static Connection connection(ServerPlayer player) {
        return (Connection) player.connection;
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.level().dimension().equals(UnknownRealm.KEY)) return;
        var root = player.getRootVehicle();
        var motion = root.getDeltaMovement();
        if (root == player && motion.equals(Vec3.ZERO) && !player.onGround()) motion = player.getKnownMovement();
        if (!finite(motion)) return;
        var tag = new CompoundTag();
        tag.putUUID("Entity", root.getUUID());
        tag.putDouble("X", motion.x);
        tag.putDouble("Y", motion.y);
        tag.putDouble("Z", motion.z);
        player.getPersistentData().put(SAVED_MOTION, tag);
    }

    /** Keep airborne reconnects in place and only use the altar repair for unsafe saved positions. */
    static boolean resume(ServerPlayer player) {
        var data = player.getPersistentData();
        var saved = data.getCompound(SAVED_MOTION);
        data.remove(SAVED_MOTION);
        if (!finite(player.position())) return false;
        var level = player.serverLevel();
        var root = player.getRootVehicle();
        wrap(root, root.getY(), true);
        var group = root.getSelfAndPassengers().toList();
        for (var entity : group) chunksReady(level, entity, entity.getBoundingBox(), true);
        if (!root.isAlive() || !clear(level, group, 0)) return false;

        var motion = root.getDeltaMovement();
        if (saved.hasUUID("Entity") && saved.getUUID("Entity").equals(root.getUUID()) && saved.contains("Y", Tag.TAG_DOUBLE)) {
            var restored = new Vec3(saved.getDouble("X"), saved.getDouble("Y"), saved.getDouble("Z"));
            if (finite(restored)) motion = restored;
        }
        root.setDeltaMovement(motion);
        if (finite(motion) && !motion.equals(Vec3.ZERO)) VerticalLoopResumePacket.send(player, root, motion);
        return true;
    }

    static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
