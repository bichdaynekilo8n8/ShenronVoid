package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.CastingSockets;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Bone adapters supply the world position of a local point using their own pose cache. */
public sealed interface VfxAttachment {
    Pose sample(ClientLevel level);

    static boolean detached(VfxAttachment attachment, ClientLevel level) {
        if (attachment instanceof Actor actor) return !actor.entity().isAlive() || actor.entity().level() != level;
        if (attachment instanceof Bone bone) return !bone.entity().isAlive() || bone.entity().level() != level;
        return false;
    }

    /** The socket decorates the muzzle. The synchronized hit segment stays independent. */
    interface ChannelSource {
        Frame frame(ClientLevel level, long cast);
    }

    record Frame(long age, Vec3 origin, Vec3 end, double radius, boolean firing, boolean locked) {
        boolean valid() {
            return age >= 0 && SharedVfx.finite(origin) && SharedVfx.finite(end) && radius > 0
                    && radius <= 32 && origin.distanceToSqr(end) <= 256 * 256;
        }
    }

    record Pose(Vec3 position, float yaw, Vec3 up) {
        public Pose(Vec3 position, float yaw) { this(position, yaw, Vec3.ZERO); }
        Vec3 transform(Vec3 offset) { return position.add(offset.yRot((float) Math.toRadians(-yaw))); }
        Pose interpolate(Pose next, float partial) {
            return new Pose(position.lerp(next.position, partial), net.minecraft.util.Mth.rotLerp(partial, yaw, next.yaw), up.lerp(next.up, partial));
        }
    }

    /** Bounded visual travel from a known world pose and tick. */
    record Motion(World origin, long start, int duration, Vec3 travel) implements VfxAttachment {
        public Motion {
            if (duration <= 0 || !SharedVfx.finite(travel)) throw new IllegalArgumentException("Invalid VFX motion");
        }

        @Override public Pose sample(ClientLevel level) {
            double age = Math.clamp((level.getGameTime() - start) / (double) duration, 0, 1);
            return new Pose(origin.position().add(travel.scale(age)).add(0, Math.sin(age * Math.PI) * .8, 0),
                    origin.yaw());
        }
    }

    record World(Vec3 position, float yaw, Vec3 up) implements VfxAttachment {
        public World(Vec3 position, float yaw) { this(position, yaw, Vec3.ZERO); }
        public World(Vec3 position) { this(position, 0); }
        @Override public Pose sample(ClientLevel level) { return new Pose(position, yaw, up); }
    }

    record Actor(Entity entity, Vec3 offset) implements VfxAttachment {
        @Override public Pose sample(ClientLevel level) {
            if (entity.level() != level || !entity.isAlive()) return null;
            var pose = new Pose(entity.position(), entity.getYRot());
            return new Pose(pose.transform(offset), pose.yaw());
        }
    }

    @FunctionalInterface
    interface BonePose {
        Pose sample(Entity entity, String bone, Vec3 offset);
    }

    /** Connects a preset to a socket already sampled by the GeckoLib casting layer. */
    static Bone castingSocket(LivingEntity actor, CastingSockets.Socket socket, Vec3 offset) {
        return new Bone(actor, socket.name(), offset, (entity, name, localOffset) -> {
            Vec3 point = CastingSocketLayer.recent(actor, socket);
            if (point == null) return null;
            var pose = new Pose(point, entity.getYRot());
            return new Pose(pose.transform(localOffset), pose.yaw());
        });
    }

    record Bone(Entity entity, String bone, Vec3 offset, BonePose adapter) implements VfxAttachment {
        @Override public Pose sample(ClientLevel level) {
            return entity.level() == level && entity.isAlive() ? adapter.sample(entity, bone, offset) : null;
        }
    }
}
