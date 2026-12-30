package com.bich.shenron.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Adapts authoritative positions from native visual packets to the shared emitter pool. */
public final class CombatVfxReceipts {
    private CombatVfxReceipts() {}

    static UUID owner(ClientLevel level, int entityId) {
        var entity = level.getEntity(entityId);
        return entity != null ? entity.getUUID() : new UUID(0x5348454e524f4eL, entityId);
    }

    public static VfxDirector.Key key(String preset, UUID owner, long cast, int slot) {
        return new VfxDirector.Key(SharedVfx.preset(preset), owner, cast ^ Long.rotateLeft(slot, 40));
    }

    public static void play(ClientLevel level, String preset, UUID owner, long cast, int slot, long started,
                            int duration, Vec3 from, Vec3 to, double radius, int rgb, double intensity) {
        play(level, key(preset, owner, cast, slot), started, duration, from, to, radius, rgb, intensity, false);
    }

    static void play(ClientLevel level, VfxDirector.Key key, long started, int duration, Vec3 from, Vec3 to,
                     double radius, int rgb, double intensity, boolean distortion) {
        if (!SharedVfx.finite(from) || to != null && !SharedVfx.finite(to) || radius <= 0 || !Double.isFinite(radius)) return;
        Vec3 axis = to == null ? Vec3.ZERO : to.subtract(from);
        float yaw = axis.horizontalDistanceSqr() == 0 ? 0 : (float) Math.toDegrees(Math.atan2(-axis.x, axis.z));
        var options = options(to, duration, radius, rgb, intensity, distortion, SharedVfx.Playback.ONCE);
        SharedVfx.update(level, key, started, started, SharedVfx.seed(key), new VfxAttachment.World(from, yaw), options);
    }

    public static void sustain(ClientLevel level, VfxDirector.Key key, VfxAttachment from, Vec3 to,
                        double radius, int rgb, double intensity, boolean distortion) {
        if (to != null && !SharedVfx.finite(to) || radius <= 0 || !Double.isFinite(radius)) return;
        SharedVfx.sustain(level, key, from, options(to, 24, radius, rgb, intensity, distortion, SharedVfx.Playback.CONTINUOUS));
    }

    private static SharedVfx.Options options(Vec3 to, int duration, double radius, int rgb, double intensity,
                                             boolean distortion, SharedVfx.Playback playback) {
        double power = Math.clamp(intensity, 0, 1.8);
        return new SharedVfx.Options(to == null ? null : new VfxAttachment.World(to), null, playback,
                duration, 1, 0, rgb, new SharedVfx.Envelope(power, power, power, SharedVfx.Easing.SMOOTH),
                SharedVfx.Lod.AUTO, null, false, false, distortion).withRadius(Math.min(radius, 32));
    }

    static void stop(ClientLevel level, VfxDirector.Key key) {
        SharedVfx.stop(level, key, level.getGameTime() + 1, 0);
    }
}
