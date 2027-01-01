package com.bich.shenron.odm;

import net.neoforged.neoforge.network.connection.ConnectionType;
import com.bich.shenron.odm.network.ODMHookSyncPayload;
import com.bich.shenron.odm.network.ODMHookUpdatePayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.bich.shenron.odm.ODMAdvancedPhysics.*;
import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;
import static org.junit.jupiter.api.Assertions.*;

class ODMAdvancedPhysicsTest {
    static final ODMConfig.Advanced BASE = tuning(.072, 4);
    private static final Sweep AIR = (position, move, velocity) -> move;
    private static final Sweep FLOOR = (position, move, velocity) ->
            new Vec3(move.x, Math.max(-position.y, move.y), move.z);

    @Test void spaceLaunchesAgainstHigherLevelAndLowerAnchors() {
        for (Vec3 point : List.of(new Vec3(0, 10, 17), new Vec3(0, .64, 17),
                new Vec3(0, -.5, 17), new Vec3(0, 10, 0))) {
            Result result = initial(Vec3.ZERO, Vec3.ZERO, true);
            for (int i = 0; i < 15; i++) result = next(result, anchor(1, point), null, BOOST, 0, 50, FLOOR);
            assertTrue(result.position().y > 1.5, () -> "failed to launch with anchor " + point);
            assertTrue(result.state().left().length() >= 1.4);
        }
    }

    @Test void ceilingAndFallingRecoveryUseBoundedLift() {
        Result result = initial(new Vec3(0, .35, 0), new Vec3(0, .7, 0), false);
        var overhead = input(BOOST, 0, false, .08, .02, false, false);
        var ceiling = step(result.state(), result.position(), result.velocity(), anchor(1, new Vec3(0, 4, 16)), null,
                overhead, 50, BASE, (position, move, velocity) -> new Vec3(move.x, Math.min(move.y, .45 - position.y), move.z));
        assertTrue(ceiling.position().y <= .450001);
        assertTrue(ceiling.velocity().y <= 0);

        Result falling = initial(new Vec3(0, 30, 0), new Vec3(0, -1.6, .1), false);
        Anchor rope = anchor(2, new Vec3(0, 13, 100));
        for (int i = 0; i < 15; i++) falling = next(falling, rope, null, BOOST, 0, 50, AIR);
        assertTrue(falling.velocity().y > -.45, () -> "expected falling recovery");
    }

    @Test void independentCablesRetainSlackAndFreeSwingWithEmptyTank() {
        var l = anchor(1, new Vec3(-3, 8, 0));
        var r = anchor(2, new Vec3(9, 2, 1));
        Result result = next(initial(Vec3.ZERO, Vec3.ZERO, false), l, r, 0, 0, 0, AIR);
        double leftLength = result.state().left().length(), rightLength = result.state().right().length();
        var approaching = initial(result.position(), new Vec3(.65, .05, .13), false, result.state());
        result = next(approaching, l, r, 0, 0, 0, AIR);
        assertEquals(leftLength, result.state().left().length(), 1e-9);
        assertEquals(rightLength, result.state().right().length(), 1e-9);
        assertTrue(result.state().left().tension() > 0);
        assertTrue(result.state().right().slack() > 0);
        assertEquals(0, result.state().right().tension());
        assertEquals(0, result.gasUsed());
        assertTrue(result.controlling());
    }

    @Test void winchSelectsOneSideAndHoldsLengthOnRelease() {
        Anchor left = anchor(1, new Vec3(-4, 8, 8)), right = anchor(2, new Vec3(4, 8, 8));
        Result start = next(initial(Vec3.ZERO, Vec3.ZERO, false), left, right, 0, 0, 25, AIR);
        Result reeling = next(start, left, right, REEL | BOOST | ORBIT_LEFT, 0, 25, AIR);
        assertTrue(reeling.state().left().length() < start.state().left().length());
        assertEquals(start.state().right().length(), reeling.state().right().length(), 1e-9);
        Result locked = next(reeling, left, right, 0, 0, 0, AIR);
        assertEquals(reeling.state().left().length(), locked.state().left().length(), 1e-9);
        Result payout = next(locked, left, right, REEL | BACK, 0, 0, AIR);
        assertEquals(BASE.payout(), payout.state().left().length() - locked.state().left().length(), 1e-9);
        assertEquals(0, payout.gasUsed());
    }

    @Test void anchorMotionAndWrapSegmentAffectConstraint() {
        Anchor stationary = anchor(2, new Vec3(0, .64, 8));
        var start = step(State.EMPTY, Vec3.ZERO, Vec3.ZERO, stationary, null, input(0, 0, false, 0, 2, false, false),
                0, tuning(0, 4), AIR);
        var moving = new Anchor(2, new Vec3(0, .64, 8.45), stationary.point(), List.of());
        var move = step(start.state(), start.position(), Vec3.ZERO, moving, null, input(0, 0, false, 0, 2, false, false),
                0, tuning(0, 4), AIR);
        assertTrue(move.velocity().z > .1);
        var wraps = List.of(new Vec3(0, .64, 4), new Vec3(2, .64, 4));
        var wrapped = new Anchor(2, stationary.point(), stationary.point(), wraps);
        var result = step(State.EMPTY, Vec3.ZERO, new Vec3(-.7, 0, 0), wrapped, null, input(0, 0, false, 0, 2, false, false),
                0, tuning(0, 4), AIR);
        assertEquals(wraps, result.state().left().anchor().wraps());
        assertTrue(result.velocity().z > 0);
    }

    @Test void releasePreservesXYZAndPassiveConstraintsDoNotAddKineticEnergy() {
        Vec3 startVelocity = new Vec3(.37, -.18, .65);
        var setup = next(initial(Vec3.ZERO, startVelocity, false), anchor(1, new Vec3(3, 8, 12)), null, 0, 0, 0, AIR);
        var noForces = input(0, 0, false, 0, 2, false, false);
        var release = step(setup.state(), setup.position(), startVelocity, null, null, noForces, 0, tuning(0, 4), AIR);
        assertEquals(startVelocity, release.velocity());
        var l = anchor(1, new Vec3(-5, 9, 0));
        var r = anchor(2, new Vec3(5, 6, 1));
        var result = step(State.EMPTY, Vec3.ZERO, startVelocity, l, r, noForces, 0, tuning(0, 4), AIR);
        for (int i = 0; i < 150; i++) {
            double energy = result.velocity().lengthSqr();
            result = step(result.state(), result.position(), result.velocity(), l, r, noForces, 0, tuning(0, 4), AIR);
            assertTrue(result.velocity().lengthSqr() <= energy + 1e-9);
            assertTrue(result.position().length() < 30);
        }
    }

    @Test void burstCannotRestartByHoldingOrSpammingAndEachUseAccumulatesGas() {
        Result result = initial(new Vec3(0, 10, 0), Vec3.ZERO, false);
        int gas = 20;
        for (int i = 0; i < 26; i++) {
            var old = result;
            result = next(result, null, null, BOOST, BURST | GAS_PRESS, gas, AIR);
            gas -= result.gasUsed();
            if (i > 0) assertTrue(result.state().burst() <= old.state().burst());
            if (i == 2) assertTrue(result.state().fraction() > 0);
        }
        assertEquals(0, result.state().burst());
        assertTrue(gas < 20);
        Result dry = next(result, anchor(1, result.position().add(0, 6, 12)), null, BOOST | REEL, 0, 0, AIR);
        assertEquals(Vec3.ZERO, dry.state().thrust());
        assertEquals(0, dry.state().left().reelVelocity());
        assertNotNull(dry.state().left());
    }

    @Test void glancingWallHitMeasuresNormalSpeedAndSweepPreventsTunneling() {
        Sweep wall = (position, move, velocity) -> new Vec3(Math.min(1 - position.x, move.x), move.y, move.z);
        var result = step(State.EMPTY, new Vec3(.95, 0, 0), new Vec3(.22, 0, 3), null, null,
                input(0, 0, false, 0, 2, false, false), 0, tuning(0, 4), wall);
        assertEquals(1, result.position().x, 1e-9);
        assertEquals(.22, result.wallImpact(), 1e-9);
        assertTrue(result.velocity().z > 2.5);
        var hard = step(State.EMPTY, Vec3.ZERO, new Vec3(7, 0, 0), null, null,
                input(0, 0, false, 0, 2, false, false), 0, tuning(0, 4), wall);
        assertEquals(1, hard.position().x, 1e-9);
        assertEquals(Mode.STAGGER, hard.state().mode());
    }

    @Test void deterministicReplayUsesRestoredPositionAndAcknowledgesInputs() {
        Anchor left = anchor(4, new Vec3(-3, 8, 9));
        var first = new ODMAdvancedPrediction.Frame(4, input(BOOST, GAS_PRESS, false, .08, 2, false, false), left, null, AIR, false);
        var later = new ODMAdvancedPrediction.Frame(5, input(BOOST | REEL, 0, false, .08, 2, false, false), left, null, AIR, false);
        var origin = new ODMAdvancedPrediction.Replay(Vec3.ZERO, new Vec3(.45, -.2, .62), State.EMPTY, 35, false, true, Torpedo.READY);
        var actual = origin.step(first, BASE).step(later, BASE);
        assertEquals(actual, origin.step(first, BASE).step(later, BASE));
        var corrected = new ODMAdvancedPrediction.Replay(new Vec3(.7, .2, 0), origin.velocity(), State.EMPTY, 35, false, true, Torpedo.READY);
        assertNotEquals(actual.position(), corrected.step(first, BASE).step(later, BASE).position());
        var packet = new ODMHookUpdatePayload(BOOST, 0, 7, 0, 0, null, 30, 0, 0, 0);
        assertTrue(packet.succeeds(6, 30));
        assertFalse(packet.succeeds(7, 29));
        assertFalse(packet.succeeds(6, 31));
    }

    @Test void repeatedRollbackAcrossVariableLatencyDoesNotAccumulateDrift() {
        var frames = new java.util.ArrayList<ODMAdvancedPrediction.Frame>();
        var authoritative = new java.util.ArrayList<ODMAdvancedPrediction.Replay>();
        var start = new ODMAdvancedPrediction.Replay(new Vec3(0, 20, 0), new Vec3(.2, -.25, .6),
                State.EMPTY, 50, false, true, Torpedo.READY);
        authoritative.add(start);
        for (int tick = 1; tick <= 96; tick++) {
            var left = tick < 34 ? anchor(1, new Vec3(-5, 31, 19)) : null;
            var right = tick >= 20 && tick < 74 ? anchor(20, new Vec3(9, 30, 35)) : null;
            int held = tick % 14 < 9 ? BOOST | ORBIT_LEFT : REEL | BACK;
            var input = input(held, 0, false, .08, 2, false, false);
            var frame = new ODMAdvancedPrediction.Frame(tick, input, left, right, AIR, false);
            frames.add(frame);
            authoritative.add(authoritative.getLast().step(frame, BASE));
            int acknowledged = Math.max(0, tick - (tick % 4 + 1));
            var prediction = authoritative.get(acknowledged);
            for (int unacknowledged = acknowledged; unacknowledged < tick; unacknowledged++) {
                prediction = prediction.step(frames.get(unacknowledged), BASE);
            }
            assertEquals(authoritative.getLast(), prediction);
        }
    }

    @Test void finiteAndReasonablyInvariantAcrossSubstepCounts() {
        var input = input(0, 0, false, .08, 2, false, false);
        Anchor zero = anchor(1, attachment(Vec3.ZERO, 0, 0));
        Result result = step(State.EMPTY, Vec3.ZERO, new Vec3(Double.NaN, 0, Double.POSITIVE_INFINITY), zero, null,
                input, 0, BASE, AIR);
        assertTrue(Double.isFinite(result.velocity().lengthSqr()));
        Vec3 extreme = new Vec3(500, -400, 300);
        var four = step(State.EMPTY, Vec3.ZERO, extreme, null, null, input, 0, tuning(0, 4), AIR);
        var six = step(State.EMPTY, Vec3.ZERO, extreme, null, null, input, 0, tuning(0, 6), AIR);
        assertTrue(four.velocity().length() <= 8.00001);
        assertTrue(four.position().distanceTo(six.position()) < .02);
    }

    @Test void torpedoAndApgUseSharedEngineWithDifferentPostureAndBudget() {
        var left = anchor(1, new Vec3(-5, 8, 12));
        var right = anchor(2, new Vec3(5, 8, 12));
        var blade = initial(Vec3.ZERO, new Vec3(0, .1, 1.1), false);
        var apg = blade;
        for (int i = 0; i < 8; i++) {
            blade = step(blade.state(), blade.position(), blade.velocity(), left, right,
                    input(BOOST | DIVE, 0, false, .08, 2, false, true), 50, BASE, AIR);
            apg = step(apg.state(), apg.position(), apg.velocity(), left, right,
                    input(BOOST | DIVE, 0, false, .08, 2, true, true), 50, BASE, AIR);
        }
        assertEquals(Mode.TORPEDO, blade.state().mode());
        assertTrue(apg.state().thrust().length() > blade.state().thrust().length());
    }

    @Test void torpedoRequiresFreshIntentAfterDurationAndCooldown() {
        int held = BOOST | DIVE;
        Torpedo mode = Torpedo.READY.update(held, false);
        assertFalse(mode.active());
        mode = mode.update(held, true);
        assertTrue(mode.active());
        for (int tick = 0; tick < 55; tick++) mode = mode.update(held, true);
        assertFalse(mode.active());
        assertEquals(0, mode.cooldown());
        assertTrue(mode.update(0, true).update(held, true).active());
    }

    @Test void divePullUpAndTransferPreservePressureAndMomentum() {
        Anchor left = anchor(1, new Vec3(-4, 18, 12));
        Anchor right = anchor(2, new Vec3(6, 17, 11));
        Result result = initial(new Vec3(0, 12, 0), new Vec3(0, -.55, .8), false);
        for (int tick = 0; tick < 8; tick++) result = next(result, left, null, BOOST | DIVE, 0, 40, AIR);
        assertEquals(Mode.DIVE, result.state().mode());
        assertTrue(result.state().thrust().y <= 0);
        Result pullUp = next(result, left, null, BOOST, 0, 40, AIR);
        assertEquals(Mode.PULL_UP, pullUp.state().mode());
        assertTrue(pullUp.state().thrust().y > 0);
        Result transfer = next(pullUp, left, right, BOOST | BACK, 0, 40, AIR);
        assertEquals(Mode.BRAKE, transfer.state().mode());
        assertNotNull(transfer.state().right());
        assertTrue(transfer.state().pressure() >= pullUp.state().pressure());
        assertTrue(transfer.velocity().length() > .2);
        Result changed = next(pullUp, left, right, 0, 0, 40, AIR);
        assertEquals(Mode.TRANSFER, changed.state().mode());
        assertNotNull(changed.state().right());
    }

    @Test void poweredWallRunAllowsOneKickBeforeLanding() {
        Sweep wall = (position, move, velocity) -> new Vec3(Math.min(1 - position.x, move.x), move.y, move.z);
        Anchor anchor = anchor(1, new Vec3(1, 18, 45));
        Result airborne = initial(new Vec3(.97, 8, 0), new Vec3(.2, 0, 1), false);
        Result contact = next(airborne, anchor, null, BOOST, GAS_PRESS, 50, wall);
        assertTrue(contact.wallImpact() > .1);
        Result running = next(contact, anchor, null, BOOST, 0, 50, wall);
        assertEquals(Mode.WALL_RUN, running.state().mode());
        Result kicked = next(running, anchor, null, BOOST, GAS_PRESS, 50, wall);
        assertEquals(Mode.WALL_KICK, kicked.state().mode());
        assertTrue(kicked.velocity().x < -.02);
        assertTrue(kicked.state().kicked());
        assertNotEquals(Mode.WALL_KICK, next(kicked, anchor, null, BOOST, GAS_PRESS, 50, wall).state().mode());
    }

    @Test void powerReelSlingshotReleaseDoesNotInjectVelocity() {
        var left = anchor(1, new Vec3(-10, 9, 0));
        var right = anchor(2, new Vec3(10, 9, 0));
        var tune = tuning(0, 4);
        var reel = input(REEL | BOOST, 0, false, 0, 2, false, false);
        var loaded = step(State.EMPTY, Vec3.ZERO, new Vec3(0, 0, 1.75), left, right, reel, 40, tune, AIR);
        assertEquals(Mode.SLINGSHOT, loaded.state().mode());
        assertTrue(loaded.state().left().reelVelocity() < 0 && loaded.state().right().reelVelocity() < 0);
        var released = step(loaded.state(), loaded.position(), loaded.velocity(), null, null,
                input(0, 0, false, 0, 2, false, false), 40, tune, AIR);
        assertEquals(Mode.SLINGSHOT_RELEASE, released.state().mode());
        assertEquals(loaded.velocity(), released.velocity());
    }

    @Test void codecsRoundTripInputsSnapshotsAndWireGeometry() {
        var aim = new ODMHookUpdatePayload.Aim(Vec3.ZERO, new Vec3(0, 0, 1));
        var input = new ODMHookUpdatePayload(BOOST | DIVE, GAS_PRESS, 19, 0, 1, aim, 55, REEL, 161, -29);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        var wireBuffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.OTHER);
        try {
            ODMHookUpdatePayload.STREAM_CODEC.encode(buffer, input);
            assertEquals(input, ODMHookUpdatePayload.STREAM_CODEC.decode(buffer));
            var anchor = new Anchor(19, new Vec3(1, 8, 5), new Vec3(1, 7.9, 5), List.of(new Vec3(2, 5, 4)));
            var result = next(initial(Vec3.ZERO, Vec3.ZERO, false), anchor, null, REEL | BOOST, 0, 30, AIR);
            var snapshot = new ODMNetworking.Motion(5, 55, 19, result.position(), result.velocity(), ODMFlightPhysics.State.EMPTY,
                    30 - result.gasUsed(), true, false, false, false, result.state(), new Torpedo(6, 31, false));
            ODMNetworking.Motion.CODEC.encode(buffer, snapshot);
            assertEquals(snapshot, ODMNetworking.Motion.CODEC.decode(buffer));
            var wire = new ODMHookSyncPayload.Wire(ODMHookSyncPayload.Phase.LATCHED, 19, 8, anchor.point(), Vec3.ZERO,
                    8, anchor.wraps(), .25F, .15F, anchor.velocity());
            var packet = new ODMHookSyncPayload(5, 19, wire, ODMHookSyncPayload.Wire.IDLE, true, 1, false, 0,
                    false, false, true, false, true, result.state().thrust(), Mode.SLINGSHOT.ordinal());
            ODMHookSyncPayload.STREAM_CODEC.encode(wireBuffer, packet);
            assertEquals(packet, ODMHookSyncPayload.STREAM_CODEC.decode(wireBuffer));
        } finally {
            buffer.release();
            wireBuffer.release();
        }
    }

    private static ODMConfig.Advanced tuning(double drag, int steps) {
        return new ODMConfig.Advanced(.22, .20, .18, .56, .31, .63, drag, .36, .70, .56,
                .002, 8, steps, 5, 12, 32, true, true, 1);
    }

    private static Anchor anchor(int id, Vec3 point) { return new Anchor(id, point, point, List.of()); }

    private static Result initial(Vec3 position, Vec3 velocity, boolean ground) {
        return initial(position, velocity, ground, State.EMPTY);
    }

    private static Result initial(Vec3 position, Vec3 velocity, boolean ground, State state) {
        return new Result(position, velocity, state, 0, ground, 0, 0, false);
    }

    private static Input input(int held, int pressed, boolean ground, double gravity, double headroom, boolean apg, boolean torpedo) {
        return new Input(held, pressed, 0, 0, gravity, ground, apg, false, torpedo, headroom, 3, .3, 128, 3, 0);
    }

    private static Result next(Result old, Anchor left, Anchor right, int held, int pressed, int gas, Sweep sweep) {
        return step(old.state(), old.position(), old.velocity(), left, right,
                input(held, pressed, old.grounded(), .08, 2, false, false), gas, BASE, sweep);
    }
}
