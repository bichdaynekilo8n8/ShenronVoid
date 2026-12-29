package com.bich.shenron.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Bone adapters supply the world position of a local point using their own pose cache. */
public sealed interface VfxAttachment {
    Pose sample(ClientLevel level);

    static boolean detached(VfxAttachment attachment, ClientLevel level) {
        if (attachment instanceof Actor actor) return actor.entity().isRemoved() || actor.entity().level() != level;
        if (attachment instanceof Bone bone) return bone.entity().isRemoved() || bone.entity().level() != level;
        return false;
    }

    record Pose(Vec3 position, float yaw) {
        Vec3 transform(Vec3 offset) { return position.add(offset.yRot((float) Math.toRadians(-yaw))); }
        Pose interpolate(Pose next, float partial) {
            return new Pose(position.lerp(next.position, partial), net.minecraft.util.Mth.rotLerp(partial, yaw, next.yaw));
        }
    }

    record World(Vec3 position, float yaw) implements VfxAttachment {
        public World(Vec3 position) { this(position, 0); }
        @Override public Pose sample(ClientLevel level) { return new Pose(position, yaw); }
    }

    record Actor(Entity entity, Vec3 offset) implements VfxAttachment {
        @Override public Pose sample(ClientLevel level) {
            if (entity.level() != level || entity.isRemoved()) return null;
            var pose = new Pose(entity.position(), entity.getYRot());
            return new Pose(pose.transform(offset), pose.yaw());
        }
    }

    @FunctionalInterface
    interface BonePose {
        Pose sample(Entity entity, String bone, Vec3 offset);
    }

    record Bone(Entity entity, String bone, Vec3 offset, BonePose adapter) implements VfxAttachment {
        @Override public Pose sample(ClientLevel level) {
            return entity.level() == level && !entity.isRemoved() ? adapter.sample(entity, bone, offset) : null;
        }
    }
}
