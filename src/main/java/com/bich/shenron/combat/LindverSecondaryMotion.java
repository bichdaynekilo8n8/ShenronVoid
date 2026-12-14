package com.bich.shenron.combat;

import com.bich.shenron.combat.LindverWingFlightRules.Mode;

/** Per-entity motion sampled at 20 Hz. Render passes only interpolate tick snapshots. */
public final class LindverSecondaryMotion {
    private static final int TAIL_BONES = 11;
    private static final int WING_JOINTS = 4;
    private static final int PITCH = 0, YAW = 1, ROLL = 2;
    private static final double TICK_SECONDS = 1.0 / 20;
    private static final int CYCLE_TICKS = 24;
    private static final double PHASE_RADIANS = Math.TAU / CYCLE_TICKS;
    // A full authored stride at the original locomotion speeds (1s walk, .6667s run).
    private static final double WALK_STRIDE = .18 * 20;
    private static final double RUN_STRIDE = .30 * 20 * .666700005531311;

    private static final Spring[] TAIL_SPRINGS = springs(TAIL_BONES, 18, 7.5, .79, .65);
    private static final Spring[] WING_SPRINGS = springs(WING_JOINTS, 24, 13, .86, .76);

    private static final class Chain {
        final double[][] angle, velocity;

        Chain(int joints) {
            angle = new double[3][joints];
            velocity = new double[3][joints];
        }

        void reset() {
            for (int axis = 0; axis < 3; axis++) {
                java.util.Arrays.fill(angle[axis], 0);
                java.util.Arrays.fill(velocity[axis], 0);
            }
        }

        void limitCurve(int axis, double budget) {
            double sum = 0;
            for (double value : angle[axis]) sum += Math.abs(value);
            if (sum <= budget) return;
            double scale = budget / sum;
            for (int i = 0; i < angle[axis].length; i++) {
                angle[axis][i] *= scale;
                velocity[axis][i] *= scale;
            }
        }

        void limitDroop(double budget) {
            double droop = 0;
            for (double pitch : angle[PITCH]) droop += Math.max(0, pitch);
            if (droop <= budget) return;
            for (int i = 0; i < TAIL_BONES; i++) {
                if (angle[PITCH][i] > 0) {
                    angle[PITCH][i] *= budget / droop;
                    velocity[PITCH][i] = Math.min(0, velocity[PITCH][i]);
                }
            }
        }
    }

    /** Exact fixed-step solution of an underdamped angular spring with a constant goal for the tick. */
    private record Spring(double position, double velocityToPosition, double positionToVelocity, double velocity) {
        static Spring of(double frequency, double damping) {
            double decay = frequency * damping;
            double oscillation = frequency * Math.sqrt(1 - damping * damping);
            double envelope = Math.exp(-decay * TICK_SECONDS);
            double cosine = envelope * Math.cos(oscillation * TICK_SECONDS);
            double sine = envelope * Math.sin(oscillation * TICK_SECONDS) / oscillation;
            return new Spring(cosine + decay * sine, sine, -frequency * frequency * sine, cosine - decay * sine);
        }

        void step(Chain from, Chain to, int axis, int joint, double goal, double limit, boolean interrupted) {
            double error = from.angle[axis][joint] - goal;
            double momentum = interrupted ? 0 : from.velocity[axis][joint];
            double angle = goal + error * position + momentum * velocityToPosition;
            double nextVelocity = error * positionToVelocity + momentum * velocity;
            to.angle[axis][joint] = clamp(angle, -limit, limit);
            to.velocity[axis][joint] = (angle > limit && nextVelocity > 0 || angle < -limit && nextVelocity < 0)
                    ? 0 : nextVelocity;
        }
    }

    private static Spring[] springs(int count, double baseFrequency, double tipFrequency,
                                    double baseDamping, double tipDamping) {
        var springs = new Spring[count];
        for (int i = 0; i < count; i++) {
            double along = i / (count - 1.0);
            springs[i] = Spring.of(mix(baseFrequency, tipFrequency, along), mix(baseDamping, tipDamping, along));
        }
        return springs;
    }

    private static final class Pose {
        final Chain tail = new Chain(TAIL_BONES), wing = new Chain(WING_JOINTS);
        boolean supported, running;
        double phase, rate, gait, gaitSpeed, gaitMotion, run, air, turn, lateral, speed, vertical;
        double forwardLoad, lateralLoad, brake, landing, contact, enabled, tailWeight;
        double activeStroke, takeoff, headYaw, headPitch, bodyPitch, bodyRoll;
    }

    private Pose previous = new Pose(), current = new Pose();
    private boolean hasPosition, initialized, hasVelocity;
    private double lastX, lastY, lastZ, lastTick, lastYaw, lastForward, lastLateral, lastVertical;

    public void samplePosition(long tick, Mode mode, boolean hidden, boolean supported,
                               boolean locomotion, boolean snapped, double scale,
                               double x, double y, double z, double yaw, double headYaw, double headPitch) {
        if (initialized && tick == lastTick) return;
        boolean tracked = hasPosition;
        double dx = tracked ? x - lastX : 0, dy = tracked ? y - lastY : 0, dz = tracked ? z - lastZ : 0;
        lastX = x;
        lastY = y;
        lastZ = z;
        hasPosition = Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        if (!hasPosition) {
            initialized = hasVelocity = false;
            return;
        }
        boolean interrupted = snapped || !tracked || LindverWingFlightRules.discontinuous(dx, dy, dz, tick - lastTick);
        double bearing = Math.toRadians(yaw);
        double forward = dz * Math.cos(bearing) - dx * Math.sin(bearing);
        double lateral = dx * Math.cos(bearing) + dz * Math.sin(bearing);
        double size = Double.isFinite(scale) ? Math.max(.25, scale) : 1;
        advance(tick, mode, hidden, supported, locomotion, interrupted,
                Math.hypot(dx, dz) / size, forward / size, lateral / size, dy / size, yaw, headYaw, headPitch);
    }

    void updateTick(double tick, Mode mode, boolean hidden, boolean teleported,
                    double horizontal, double vertical, double yaw, double headYaw, double headPitch) {
        advance(tick, mode, hidden, !mode.airborne(), true, teleported,
                horizontal, horizontal, 0, vertical, yaw, headYaw, headPitch);
    }

    private void advance(double tick, Mode mode, boolean hidden, boolean supported, boolean locomotion,
                         boolean teleported, double horizontal, double forward, double lateral, double vertical,
                         double yaw, double headYaw, double headPitch) {
        if (!Double.isFinite(tick) || !Double.isFinite(horizontal) || !Double.isFinite(forward)
                || !Double.isFinite(lateral) || !Double.isFinite(vertical) || !Double.isFinite(yaw)
                || !Double.isFinite(headYaw) || !Double.isFinite(headPitch)) {
            initialized = hasPosition = hasVelocity = false;
            return;
        }
        if (initialized && tick == lastTick) return;
        if (!initialized || tick < lastTick) {
            initialized = true;
            hasVelocity = false;
            lastTick = tick;
            lastYaw = yaw;
            initialize(previous, tick, mode, hidden, supported, locomotion, headYaw, headPitch);
            initialize(current, tick, mode, hidden, supported, locomotion, headYaw, headPitch);
            return;
        }

        boolean interrupted = teleported || tick - lastTick != 1;
        double speed = interrupted ? 0 : horizontal;
        double climb = interrupted ? 0 : vertical;
        double turn = interrupted ? 0 : clamp(wrap(yaw - lastYaw), -19, 19);
        double forwardLoad = interrupted || !hasVelocity ? 0 : clamp(forward - lastForward, -.44, .44);
        double lateralLoad = interrupted || !hasVelocity ? 0 : clamp(lateral - lastLateral, -.44, .44);
        double touchdown = supported && !interrupted && !current.supported && hasVelocity
                ? clamp(-Math.min(lastVertical, current.vertical) / .45, 0, 1) : 0;
        lastTick = tick;
        lastYaw = yaw;
        lastForward = forward;
        lastLateral = lateral;
        lastVertical = vertical;
        hasVelocity = !interrupted;
        var storage = previous;
        previous = current;
        current = storage;
        current.rate = approach(previous.rate, cadence(mode), 5);
        current.phase = previous.phase + (previous.rate + current.rate) * .5;
        current.air = approach(previous.air, mode.airborne() ? 1 : 0, mode == Mode.LAND ? 4 : 7);
        current.supported = supported;
        current.enabled = approach(previous.enabled, hidden ? 0 : 1, 17);
        current.tailWeight = approach(previous.tailWeight, locomotion ? 1 : .37, 8);
        current.turn = approach(previous.turn, turn, 9);
        current.lateral = approach(previous.lateral, interrupted ? 0 : lateral, 9);
        current.speed = approach(previous.speed, speed, 8);
        current.vertical = approach(previous.vertical, climb, 7);
        current.forwardLoad = approach(previous.forwardLoad, forwardLoad, 10);
        current.lateralLoad = approach(previous.lateralLoad, lateralLoad, 10);
        current.brake = approach(previous.brake, mode == Mode.BRAKE ? 1 : 0, 8);
        current.landing = approach(previous.landing, mode == Mode.LAND ? 1 : 0, mode == Mode.LAND ? 18 : 5);
        current.contact = Math.max(touchdown, approach(previous.contact, 0, 13));
        current.activeStroke = approach(previous.activeStroke, stroke(mode), 7);
        current.takeoff = mode == Mode.TAKEOFF
                ? Math.min(1, previous.takeoff + 1.0 / LindverWingFlightRules.TAKEOFF_TICKS)
                : approach(previous.takeoff, 0, 12);
        current.headYaw = approach(previous.headYaw, headYaw, 15);
        current.headPitch = approach(previous.headPitch, headPitch, 15);

        boolean groundStride = supported && locomotion && !hidden && (mode == Mode.FOLDED || mode == Mode.LAND);
        current.gaitSpeed = groundStride && speed >= .004 ? mix(previous.gaitSpeed, speed, .55) : 0;
        current.running = LindverMovementPolicy.useRunAnimation(previous.running, current.gaitSpeed);
        current.run = approach(previous.run, current.running ? 1 : 0, 8);
        current.gaitMotion = approach(previous.gaitMotion,
                groundStride ? clamp((speed - .015) / .15, 0, 1) : 0, 9);
        current.gait = previous.gait + (groundStride ? clamp(speed / mix(WALK_STRIDE, RUN_STRIDE, current.run), 0, .22) : 0);

        double slope = Math.toDegrees(Math.atan2(current.vertical, .36 + current.speed));
        double lean = clamp(slope * .57 - current.speed * 12 + current.brake * 9 - current.forwardLoad * 12, -26, 24);
        current.bodyPitch = approach(previous.bodyPitch,
                lean * current.air - current.landing * 2.6 - current.contact * 2.4, 9);
        double bank = -current.turn * 1.45 - current.lateral * 7 - current.lateralLoad * 10;
        current.bodyRoll = approach(previous.bodyRoll, clamp(bank, -22, 22) * current.air, 9);
        updateWings(mode, interrupted);
        updateTail(turn, interrupted);
    }

    private static void initialize(Pose pose, double tick, Mode mode, boolean hidden, boolean supported,
                                   boolean locomotion, double headYaw, double headPitch) {
        pose.phase = (tick % CYCLE_TICKS + CYCLE_TICKS) % CYCLE_TICKS;
        pose.rate = cadence(mode);
        pose.gait = pose.gaitSpeed = pose.gaitMotion = pose.run = 0;
        pose.running = false;
        pose.air = mode.airborne() ? 1 : 0;
        pose.supported = supported;
        pose.activeStroke = stroke(mode);
        pose.turn = pose.lateral = pose.speed = pose.vertical = pose.forwardLoad = pose.lateralLoad = 0;
        pose.brake = pose.landing = pose.contact = pose.takeoff = pose.bodyPitch = pose.bodyRoll = 0;
        pose.enabled = hidden ? 0 : 1;
        pose.tailWeight = locomotion ? 1 : .37;
        pose.headYaw = headYaw;
        pose.headPitch = headPitch;
        pose.wing.reset();
        pose.tail.reset();
        for (int i = 0; i < TAIL_BONES; i++)
            pose.tail.angle[PITCH][i] = mode == Mode.HOVER ? .35 : .12;
    }

    private void updateTail(double turn, boolean interrupted) {
        double phase = current.phase * PHASE_RADIANS;
        double stride = current.gait * Math.TAU;
        double moving = clamp(current.speed / .65, 0, 1);
        double followYaw = -turn * (.30 + .10 * current.air)
                - current.lateral * 1.6 - current.lateralLoad * 4.4;
        double followPitch = (-current.vertical * 8 - current.speed * 1.4) * current.air
                - current.run * .85 + current.forwardLoad * 5.4 - current.brake * 1.4 + current.contact * 2.3
                - current.takeoff * (1 - current.takeoff) * 4;
        for (int i = 0; i < TAIL_BONES; i++) {
            double along = i / 10.0;
            double floorWeight = 1 - current.air;
            double step = Math.sin(stride - .72 - along * .95) * current.gaitMotion * (1 - current.run * .72);
            double idle = Math.sin(phase * .35 - along * .8) * floorWeight * (1 - current.gaitMotion) * along;
            double lift = Math.cos(phase - 3.95 - along * .68) * current.activeStroke;
            double yaw = followYaw * (1 - .69 * along) + step * .75 + idle * .42;
            double pitch = followPitch * (1 - .68 * along) + lift * .88 + step * .28
                    + (.18 + along * .38) * (1 - moving) * (1 - current.run * .68);
            double roll = -yaw * .26 + step * .17;
            if (i != 0) {
                yaw = mix(yaw, previous.tail.angle[YAW][i - 1], .54);
                pitch = mix(pitch, previous.tail.angle[PITCH][i - 1], .58);
                roll = mix(roll, previous.tail.angle[ROLL][i - 1], .56);
            }
            var spring = TAIL_SPRINGS[i];
            spring.step(previous.tail, current.tail, YAW, i, yaw, 4, interrupted);
            spring.step(previous.tail, current.tail, PITCH, i, pitch, 3.1, interrupted);
            spring.step(previous.tail, current.tail, ROLL, i, roll, 1.5, interrupted);
        }
        current.tail.limitCurve(YAW, 27);
        current.tail.limitCurve(PITCH, 18);
        current.tail.limitCurve(ROLL, 8);
        // Positive local X lowers this +Z chain. Retain clearance while the authored feet support the rig.
        current.tail.limitDroop(4.5 + current.air * 13.5);
    }

    private void updateWings(Mode mode, boolean interrupted) {
        double phase = current.phase * PHASE_RADIANS;
        double gait = current.gait * Math.TAU;
        double folded = (1 - current.air) * (1 - current.landing);
        double run = current.run * current.gaitMotion;
        double walk = (1 - current.run) * current.gaitMotion;
        double turnFlare = clamp(Math.abs(current.turn) / 12 + Math.max(0, -current.forwardLoad) * 2, 0, 1);
        for (int i = 0; i < WING_JOINTS; i++) {
            double along = i / (WING_JOINTS - 1.0);
            double lag = phase - along * .38;
            // Follow the authored downstroke, including recoil as the wing unloads on the upstroke.
            // The authored root's first harmonic moves down fastest near phase 3.7 radians.
            double downstroke = Math.cos(lag - 3.7);
            double load = (downstroke + .42 * (downstroke * downstroke - .5)) * current.activeStroke;
            double step = Math.cos(gait * 2 - along * .85);
            double breathing = Math.sin(phase * .39 - along * .26) * (1 - current.gaitMotion);
            double flare = current.landing * (5.4 - i * .52) + current.brake * (3.1 - along);
            // Lead with the shoulder as the authored takeoff opens, then load the outboard joints.
            double opening = current.takeoff * (1 - current.takeoff) * (along * 12 - 4);
            double pitch = flare - current.contact * (2 - along) - current.vertical * (2.5 - along)
                    + load * (1.35 + along * 1.85) + opening
                    + folded * (breathing * .48 + step * (walk * 1.2 + run * .62) - run * 1.25);
            double tuck = mode == Mode.DIVE ? clamp(-current.vertical * 2 + current.speed * .52, 0, 1) * current.air : 0;
            double yaw = folded * (-run * (1 - .8 * turnFlare) * (2.4 + along * 1.2) + walk * step * .42)
                    - tuck * (1.4 + along * 2.1) + current.brake * (1.2 + along)
                    + current.landing * (1 + along * .55) + Math.min(0, load) * along * 1.2;
            double roll = folded * (breathing * .25 + run * (1.4 - turnFlare * 2.2) + walk * step * .46)
                    + along * (load * 1.3 + current.vertical * .8) + tuck * (1.1 + along * 1.15);
            var spring = WING_SPRINGS[i];
            spring.step(previous.wing, current.wing, PITCH, i, pitch, 7, interrupted);
            spring.step(previous.wing, current.wing, YAW, i, yaw, 4.5, interrupted);
            spring.step(previous.wing, current.wing, ROLL, i, roll, 4.5, interrupted);
        }
    }

    private static double cadence(Mode mode) {
        return switch (mode) {
            case TAKEOFF -> 1.20;
            case CLIMB -> 1.11;
            case HOVER -> 1.00;
            case CRUISE -> .90;
            case DIVE, BRAKE -> .83;
            case GLIDE -> .68;
            default -> .87;
        };
    }

    private static double stroke(Mode mode) {
        return switch (mode) {
            case TAKEOFF, CLIMB -> 1;
            case HOVER -> .84;
            case CRUISE -> .57;
            case DIVE, BRAKE -> .31;
            case GLIDE -> .10;
            default -> 0;
        };
    }

    /** Seconds supplied to the wing Molang expressions. The 1.2s cycle spans 24 phase ticks. */
    public double flightTime(float partial) {
        return mix(previous.phase, current.phase, fraction(partial)) * TICK_SECONDS;
    }

    public double flightPhase(float partial) {
        return mix(previous.phase, current.phase, fraction(partial)) % CYCLE_TICKS / CYCLE_TICKS;
    }

    public double gaitPhase(float partial) {
        return mix(previous.gait, current.gait, fraction(partial)) % 1;
    }

    public boolean movingOnGround() { return current.gaitSpeed > .015; }
    public boolean runningOnGround() { return current.running; }

    public boolean settling() {
        return current.air > .035 || current.landing > .035 || current.contact > .035;
    }

    public float bodyPitch(float partial) {
        return radians(mix(previous.bodyPitch, current.bodyPitch, fraction(partial)) * weight(partial));
    }

    public float longitudinalLoad(float partial) {
        return (float) mix(previous.forwardLoad, current.forwardLoad, fraction(partial));
    }

    public float bodyRoll(float partial) {
        return radians(mix(previous.bodyRoll, current.bodyRoll, fraction(partial)) * weight(partial));
    }

    public float bodyLift(float partial) {
        double t = fraction(partial), phase = flightTime(partial) * 20 * PHASE_RADIANS;
        double vertical = Math.abs(mix(previous.vertical, current.vertical, t));
        double lift = Math.cos(phase - 3.95) * mix(previous.activeStroke, current.activeStroke, t);
        return (float) ((lift * .88 * clamp(1 - vertical / .14, 0, 1)
                - mix(previous.landing, current.landing, t) * .43
                - mix(previous.contact, current.contact, t) * .50) * weight(partial));
    }

    public float tailYaw(int segment, float partial) { return tailAngle(YAW, segment, partial); }
    public float tailPitch(int segment, float partial) { return tailAngle(PITCH, segment, partial); }
    public float tailRoll(int segment, float partial) { return tailAngle(ROLL, segment, partial); }

    private float tailAngle(int axis, int segment, float partial) {
        double t = fraction(partial);
        return radians(mix(previous.tail.angle[axis][segment], current.tail.angle[axis][segment], t)
                * mix(previous.tailWeight, current.tailWeight, t) * weight(partial));
    }

    public float wingPitch(int joint, float partial) { return wingAngle(PITCH, joint, partial); }

    public float wingYaw(int joint, int side, float partial) {
        double turn = mix(previous.turn, current.turn, fraction(partial));
        return side * wingAngle(YAW, joint, partial)
                + radians(clamp(-turn * (.34 - .058 * joint), -4.5, 4.5) * weight(partial));
    }

    public float wingRoll(int joint, int side, float partial) {
        double t = fraction(partial);
        double turn = mix(previous.turn, current.turn, t);
        double lateral = mix(previous.lateralLoad, current.lateralLoad, t);
        return side * wingAngle(ROLL, joint, partial)
                + radians(clamp((turn + lateral * 8) * (.38 - .061 * joint), -5.2, 5.2) * weight(partial));
    }

    private float wingAngle(int axis, int joint, float partial) {
        return radians(mix(previous.wing.angle[axis][joint], current.wing.angle[axis][joint], fraction(partial))
                * weight(partial));
    }

    public float headYaw(float partial) { return radians(mix(previous.headYaw, current.headYaw, fraction(partial))); }
    public float headPitch(float partial) { return radians(mix(previous.headPitch, current.headPitch, fraction(partial))); }

    private double weight(float partial) { return mix(previous.enabled, current.enabled, fraction(partial)); }
    private static double fraction(float partial) { return Float.isFinite(partial) ? clamp(partial, 0, 1) : 1; }
    private static double approach(double from, double to, double rate) {
        return mix(from, to, -Math.expm1(-rate * TICK_SECONDS));
    }
    private static double mix(double from, double to, double weight) { return from + (to - from) * weight; }
    private static float radians(double degrees) { return (float) Math.toRadians(degrees); }
    private static double clamp(double value, double low, double high) { return Math.max(low, Math.min(high, value)); }
    private static double wrap(double degrees) {
        degrees %= 360;
        return degrees >= 180 ? degrees - 360 : degrees < -180 ? degrees + 360 : degrees;
    }
}
