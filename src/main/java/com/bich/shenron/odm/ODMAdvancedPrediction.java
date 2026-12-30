package com.bich.shenron.odm;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

final class ODMAdvancedPrediction {
    private static final int HISTORY = 48;
    private static final Frame[] frames = new Frame[HISTORY];
    private static ODMAdvancedPhysics.State state = ODMAdvancedPhysics.State.EMPTY;
    private static ODMAdvancedPhysics.Torpedo torpedo = ODMAdvancedPhysics.Torpedo.READY;
    private static ODMNetworking.Motion pending;
    private static HookPoint pendingLeft, pendingRight;
    private static int gas = -1, frameNumber;
    private static long lastTick = Long.MIN_VALUE, lastSnapshot = Long.MIN_VALUE;
    private static boolean active, stepped;
    private static Vec3 acceleration = Vec3.ZERO, visualOffset = Vec3.ZERO, previousOffset = Vec3.ZERO;

    record Frame(int sequence, ODMAdvancedPhysics.Input input, ODMAdvancedPhysics.Anchor left,
                 ODMAdvancedPhysics.Anchor right, ODMAdvancedPhysics.Sweep collision, boolean torpedoSkill) {}

    record Replay(Vec3 position, Vec3 velocity, ODMAdvancedPhysics.State state, int gas, boolean grounded,
                  boolean controls, ODMAdvancedPhysics.Torpedo torpedo) {
        Replay step(Frame frame, ODMConfig.Advanced tune) {
            var drive = torpedo.update(frame.input.held(), ODMAdvancedPhysics.Torpedo.eligible(frame.input.held(), frame.left,
                    frame.right, frame.torpedoSkill && (gas > 0 || frame.input.creative()), grounded, velocity));
            var input = frame.input.grounded(grounded).torpedo(drive.active());
            var result = ODMAdvancedPhysics.step(state, position, velocity, frame.left, frame.right, input, gas, tune, frame.collision);
            return new Replay(result.position(), result.velocity(), result.state(), gas - result.gasUsed(),
                    result.grounded(), result.controlling(), drive);
        }
    }

    private ODMAdvancedPrediction() {}

    static ODMAdvancedPhysics.State state() { return state; }
    static Vec3 acceleration() { return acceleration; }
    static int gas() { return gas; }
    static Vec3 cameraOffset(float partial) { return previousOffset.lerp(visualOffset, partial); }

    static void frameTick() {
        previousOffset = visualOffset;
        visualOffset = visualOffset.scale(.62);
        if (visualOffset.lengthSqr() < 1e-6) visualOffset = Vec3.ZERO;
        acceleration = acceleration.scale(.68);
    }

    static void motion(ODMNetworking.Motion snapshot, HookPoint left, HookPoint right) {
        if (snapshot.tick() < lastSnapshot) return;
        pending = snapshot;
        pendingLeft = left;
        pendingRight = right;
        lastSnapshot = snapshot.tick();
    }

    static boolean travel(LocalPlayer player, ItemStack gear, int held, int pressed, int sequence,
                          float yaw, float pitch, ODMAdvancedPhysics.Anchor left, ODMAdvancedPhysics.Anchor right, boolean torpedoSkill) {
        long tick = player.level().getGameTime();
        if (lastTick == tick) return stepped;
        lastTick = tick;
        stepped = false;
        var tune = ODMConfig.advancedTuning();
        if (pending != null) reconcile(player, tune, sequence);
        if (gas < 0) state = ODMAdvancedPhysics.State.start(ODMFlight.fraction(gear));
        if (gas < 0 || !active && state.burst() == 0 && state.coast() == 0) gas = OdmItems.getGasFromGear(gear);
        torpedo = torpedo.update(held, ODMAdvancedPhysics.Torpedo.eligible(held, left, right,
                torpedoSkill && (gas > 0 || player.isCreative()), player.onGround(), player.getDeltaMovement()));
        TorpedoHitbox.set(player, torpedo.active());
        var input = ODMAdvancedWorld.input(player, gear, held, pressed, yaw, pitch, torpedo.active(), tune);
        if (!ODMAdvancedPhysics.owns(state, left, right, input, gas)) {
            ODMNetworking.setLocalPilot(null);
            active = false;
            state = state.parked(player.onGround());
            return false;
        }
        var collision = ODMAdvancedWorld.collisionFrame(player, tune.safetySpeed());
        Vec3 velocity = player.getDeltaMovement();
        var result = ODMAdvancedPhysics.step(state, player.position(), velocity, left, right, input,
                gas, tune, (position, displacement, speed) -> ODMAdvancedWorld.move(player, position, displacement, speed));
        frames[Math.floorMod(frameNumber++, HISTORY)] = new Frame(sequence, input, left, right, collision, torpedoSkill);
        state = result.state();
        gas -= result.gasUsed();
        acceleration = acceleration.lerp(result.velocity().subtract(velocity), .55);
        player.setDeltaMovement(result.velocity());
        active = result.controlling();
        stepped = true;
        ODMNetworking.setLocalPilot(active ? player : null);
        return true;
    }

    private static void reconcile(LocalPlayer player, ODMConfig.Advanced tune, int currentSequence) {
        ODMNetworking.Motion snapshot = pending;
        pending = null;
        if (!snapshot.controlling() && !active && !snapshot.closed()) {
            pendingLeft = pendingRight = null;
            torpedo = snapshot.torpedoDrive();
            return;
        }
        var replay = new Replay(snapshot.position(), snapshot.velocity(), snapshot.advanced(), snapshot.gas(),
                snapshot.onGround(), snapshot.controlling(), snapshot.torpedoDrive());
        var authoritative = replay;
        int first = Math.max(0, frameNumber - HISTORY);
        Frame oldest = frames[Math.floorMod(first, HISTORY)];
        boolean complete = frameNumber < HISTORY || oldest != null && oldest.sequence <= snapshot.sequence() + 1;
        if (complete && !snapshot.closed()) {
            for (int i = first; i < frameNumber; i++) {
                Frame frame = frames[Math.floorMod(i, HISTORY)];
                if (frame == null || frame.sequence <= snapshot.sequence() || frame.sequence > currentSequence) continue;
                if (frame.collision instanceof ODMAdvancedWorld.CollisionFrame collision && !collision.covers(replay.position)) {
                    complete = false;
                    replay = authoritative;
                    break;
                }
                int ack = snapshot.sequence();
                var left = replayAnchor(frame.left, pendingLeft, snapshot.advanced().left(), ack);
                var right = replayAnchor(frame.right, pendingRight, snapshot.advanced().right(), ack);
                replay = replay.step(new Frame(frame.sequence, frame.input, left, right, frame.collision, frame.torpedoSkill), tune);
            }
        }
        pendingLeft = pendingRight = null;
        if (!complete || snapshot.closed()) {
            Arrays.fill(frames, null);
            frameNumber = 0;
        }
        state = replay.state;
        torpedo = replay.torpedo;
        gas = replay.gas;
        active = replay.controls;
        ODMNetworking.setLocalPilot(active ? player : null);
        if (snapshot.closed()) return;
        Vec3 position = replay.position;
        Vec3 correction = position.subtract(player.position());
        if (correction.lengthSqr() > .0196 && ODMFlight.loaded(player, net.minecraft.core.BlockPos.containing(position))
                && player.level().noCollision(player, player.getBoundingBox().move(correction))) {
            player.setPos(position);
            if (correction.lengthSqr() < 2.25) {
                visualOffset = ODMAdvancedPhysics.limit(visualOffset.subtract(correction), .8);
                previousOffset = visualOffset;
            } else {
                visualOffset = previousOffset = Vec3.ZERO;
            }
        }
        player.setOnGround(replay.grounded);
        player.setDeltaMovement(replay.velocity);
    }

    private static ODMAdvancedPhysics.Anchor replayAnchor(ODMAdvancedPhysics.Anchor predicted, HookPoint wire,
                                                           ODMAdvancedPhysics.Rope authoritative, int acknowledged) {
        if (predicted == null || predicted.castId() > acknowledged) return predicted;
        if (wire == null || wire.castId() != predicted.castId() || wire.isRetracting) return null;
        if (authoritative == null) return wire.isExtending ? predicted : null;
        var anchor = authoritative.anchor();
        if (anchor.castId() != predicted.castId() || anchor.velocity().lengthSqr() > 1e-6) return predicted;
        return new ODMAdvancedPhysics.Anchor(anchor.castId(), anchor.point(), anchor.previous(), predicted.wraps());
    }

    static void clear() {
        Arrays.fill(frames, null);
        frameNumber = 0;
        pending = null;
        pendingLeft = pendingRight = null;
        active = stepped = false;
        lastTick = lastSnapshot = Long.MIN_VALUE;
        gas = -1;
        state = ODMAdvancedPhysics.State.EMPTY;
        torpedo = ODMAdvancedPhysics.Torpedo.READY;
        acceleration = visualOffset = previousOffset = Vec3.ZERO;
    }
}
