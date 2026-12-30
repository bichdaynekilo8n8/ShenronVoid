package com.bich.shenron.odm;

import com.bich.shenron.odm.network.ODMHookSyncPayload.Phase;
import com.bich.shenron.odm.network.ODMHookSyncPayload.Wire;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.odm.network.ODMHookSyncPayload.EXTEND_TICKS;
import static com.bich.shenron.odm.network.ODMHookSyncPayload.RETRACT_TICKS;

final class HookPoint {
    record Retraction(Vec3 head, java.util.List<Vec3> wraps) {}
    final boolean isExtending, isRetracting;
    private final Wire wire;
    private final Vec3 previousAnchor;
    private final long receivedTick, phaseStart;

    HookPoint(Wire wire, HookPoint previous, long now) {
        this.wire = wire;
        isExtending = wire.phase() == Phase.EXTENDING;
        isRetracting = wire.phase() == Phase.RETRACTING;
        receivedTick = now;
        boolean samePhase = previous != null && previous.wire.phase() == wire.phase() && previous.castId() == wire.castId();
        phaseStart = samePhase ? previous.phaseStart : now - wire.age();
        previousAnchor = samePhase ? previous.anchor(now, 0) : wire.anchor();
    }

    Vec3 getCurrentPosition() { return head(wire.origin(), RemoteHookTracker.time(), 0); }
    long phaseStart() { return phaseStart; }
    int castId() { return wire.castId(); }
    Phase phase() { return wire.phase(); }
    Vec3 anchor() { return wire.anchor(); }
    float slack() { return wire.slack(); }
    float tension() { return wire.tension(); }
    java.util.List<Vec3> wraps() { return wire.wraps(); }
    ODMAdvancedPhysics.Anchor geometry(long tick) {
        Vec3 velocity = wire.anchorVelocity();
        Vec3 sample = wire.anchor().add(velocity.scale(Math.clamp(tick - receivedTick, 0, 2)));
        return new ODMAdvancedPhysics.Anchor(castId(), sample, sample.subtract(velocity), wire.wraps());
    }

    Vec3 head(Vec3 origin, long tick, float partial) {
        Vec3 anchor = anchor(tick, partial);
        if (isExtending) return (ODMNetworking.advancedProfile() ? wire.origin() : origin).lerp(anchor, progress(tick, partial));
        if (isRetracting) return retraction(origin, tick, partial).head();
        return anchor;
    }

    Retraction retraction(Vec3 origin, long tick, float partial) {
        Vec3 anchor = anchor(tick, partial);
        var wraps = wire.wraps();
        double retained = 1 - progress(tick, partial);
        if (wraps.isEmpty()) return new Retraction(origin.lerp(anchor, retained), wraps);
        Vec3 cursor = origin;
        double total = 0;
        for (Vec3 bend : wraps.reversed()) {
            total += cursor.distanceTo(bend);
            cursor = bend;
        }
        double remaining = (total + cursor.distanceTo(anchor)) * retained;
        cursor = origin;
        for (int index = wraps.size() - 1; index >= 0; index--) {
            Vec3 bend = wraps.get(index);
            double distance = cursor.distanceTo(bend);
            if (distance > 1e-6 && remaining < distance)
                return new Retraction(cursor.lerp(bend, Math.max(0, remaining / distance)), wraps.subList(index + 1, wraps.size()));
            remaining -= distance;
            cursor = bend;
        }
        double distance = cursor.distanceTo(anchor);
        return new Retraction(distance < 1e-6 ? anchor : cursor.lerp(anchor, Math.clamp(remaining / distance, 0, 1)), wraps);
    }

    private Vec3 anchor(long tick, float partial) {
        return previousAnchor.lerp(wire.anchor(), Math.clamp((tick - receivedTick + partial) * 0.5, 0, 1));
    }

    float progress(long tick, float partial) {
        int duration = isRetracting ? RETRACT_TICKS : Math.max(1, wire.duration());
        return Math.clamp((tick - phaseStart + partial) / duration, 0, 1);
    }
}
