package com.bich.shenron.odm;

import com.bich.shenron.odm.network.ODMHookSyncPayload.Phase;
import com.bich.shenron.odm.network.ODMHookSyncPayload.Wire;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.odm.network.ODMHookSyncPayload.EXTEND_TICKS;
import static com.bich.shenron.odm.network.ODMHookSyncPayload.RETRACT_TICKS;

final class HookPoint {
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

    Vec3 head(Vec3 origin, long tick, float partial) {
        Vec3 anchor = anchor(tick, partial);
        if (isExtending) return origin.lerp(anchor, progress(tick, partial));
        if (isRetracting) return origin.lerp(anchor, 1 - progress(tick, partial));
        return anchor;
    }

    private Vec3 anchor(long tick, float partial) {
        return previousAnchor.lerp(wire.anchor(), Math.clamp((tick - receivedTick + partial) * 0.5, 0, 1));
    }

    float progress(long tick, float partial) {
        int duration = isRetracting ? RETRACT_TICKS : EXTEND_TICKS;
        return Math.clamp((tick - phaseStart + partial) / duration, 0, 1);
    }
}
