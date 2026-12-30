package com.bich.shenron.odm;

import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;

/** Fixed 20 TPS integration with time-indexed geometry supplied by the caller. */
final class ODMAdvancedPhysics {
    static final int GAS_SCALE = 1_000_000;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double MIN_LENGTH = 1.4;

    enum Mode { FREE, SWING, LAUNCH, CRUISE, PENDULUM, SLINGSHOT, SLINGSHOT_RELEASE, TRANSFER, DIVE, PULL_UP,
        BURST, BRAKE, WALL_RUN, WALL_KICK, TORPEDO, SLIDE, ROLL, STAGGER }

    // Wraps run from the anchor toward the pilot.
    record Anchor(int castId, Vec3 point, Vec3 previous, List<Vec3> wraps) {
        Vec3 end() { return wraps.isEmpty() ? point : wraps.getLast(); }
        Vec3 velocity() { return wraps.isEmpty() ? point.subtract(previous) : Vec3.ZERO; }

        double wrappedLength() {
            double length = 0;
            Vec3 start = point;
            for (Vec3 bend : wraps) {
                length += bend.distanceTo(start);
                start = bend;
            }
            return length;
        }
    }

    record Rope(Anchor anchor, Vec3 attachment, double length, double targetLength, double reelVelocity,
                double tension, double slack, double compliance, int age) {}

    record Torpedo(int ticks, int cooldown, boolean armed) {
        static final Torpedo READY = new Torpedo(0, 0, true);

        Torpedo update(int held, boolean eligible) {
            int recovery = Math.max(0, cooldown - 1);
            boolean intent = (held & (BOOST | DIVE)) == (BOOST | DIVE);
            if (!intent) return new Torpedo(0, recovery, true);
            if (!eligible) return new Torpedo(0, recovery, armed);
            if (armed && recovery == 0) return new Torpedo(20, 45, false);
            return new Torpedo(Math.max(0, ticks - 1), recovery, armed);
        }

        boolean active() { return ticks > 0; }

        static boolean eligible(int held, Anchor left, Anchor right, boolean ready, boolean grounded, Vec3 velocity) {
            return ready && left != null && right != null && !grounded && velocity.lengthSqr() > .09
                    && (held & (REEL | BACK | ORBIT_LEFT | ORBIT_RIGHT)) == 0;
        }
    }

    record State(double pressure, Vec3 thrust, int fraction, Rope left, Rope right, Mode mode,
                 int ignition, int burst, int cooldown, int coast, int launch, double launchY,
                 Vec3 wall, int wallTicks, boolean kicked, int impactCooldown, int modeTicks) {
        static final State EMPTY = start(0);
        static State start(int fraction) {
            return new State(0, Vec3.ZERO, fraction, null, null, Mode.FREE,
                    0, 0, 0, 0, 0, 0, Vec3.ZERO, 0, false, 0, 0);
        }

        State parked(boolean grounded) {
            return new State(0, Vec3.ZERO, fraction, null, null, Mode.FREE, 0, 0, 0, 0,
                    0, 0, Vec3.ZERO, 0, !grounded && kicked, 0, 0);
        }
    }

    record Input(int held, int pressed, float yaw, float pitch, double gravity, boolean grounded,
                 boolean apg, boolean creative, boolean torpedo, double headroom, double clearance,
                 double gasRate, double range, double floorFriction, double floorRestitution) {
        Input grounded(boolean value) {
            return new Input(held, pressed, yaw, pitch, gravity, value, apg, creative, torpedo,
                    headroom, clearance, gasRate, range, floorFriction, floorRestitution);
        }

        Input torpedo(boolean value) {
            return new Input(held, pressed, yaw, pitch, gravity, grounded, apg, creative, value,
                    headroom, clearance, gasRate, range, floorFriction, floorRestitution);
        }
    }

    interface Sweep {
        Vec3 move(Vec3 position, Vec3 displacement, Vec3 velocity);
    }

    record Result(Vec3 position, Vec3 velocity, State state, int gasUsed, boolean grounded,
                  double wallImpact, double groundImpact, boolean controlling) {}

    private ODMAdvancedPhysics() {}

    static Vec3 attachment(Vec3 feet, float yaw, int side) {
        double angle = Math.toRadians(yaw);
        double width = side == 0 ? .30 : -.30;
        return feet.add(StrictMath.cos(angle) * width, .64, StrictMath.sin(angle) * width);
    }

    static boolean owns(State state, Anchor left, Anchor right, Input input, int gas) {
        return left != null || right != null || state.burst > 0 || state.coast > 0
                || state.left != null || state.right != null || input.torpedo || startBurst(state, input, gas);
    }

    private static boolean startBurst(State state, Input input, int gas) {
        return (input.pressed & BURST) != 0 && (input.held & BOOST) != 0 && state.cooldown == 0
                && (input.creative || gas > 0);
    }

    static Result step(State old, Vec3 position, Vec3 velocity, Anchor left, Anchor right, Input input,
                       int gas, ODMConfig.Advanced tune, Sweep sweep) {
        velocity = limit(velocity, tune.safetySpeed());
        boolean hooked = left != null || right != null;
        boolean fueled = input.creative || gas > 0;
        int held = input.held;
        boolean boost = (held & BOOST) != 0;
        boolean reel = hooked && (held & REEL) != 0;
        boolean brake = (held & BACK) != 0 && !reel;
        boolean dive = (held & DIVE) != 0 && !reel && !brake;
        int orbit = reel ? 0 : Integer.signum((held & ORBIT_RIGHT) - (held & ORBIT_LEFT));
        boolean climb = (held & CLIMB) != 0 && !brake && !reel;
        boolean torpedo = input.torpedo && fueled;
        int burst = Math.max(0, old.burst - 1);
        int cooldown = Math.max(0, old.cooldown - 1);
        if (!hooked && startBurst(old, input, gas)) {
            burst = tune.burstTicks();
            cooldown = tune.burstCooldown();
        }
        if (!fueled) burst = 0;
        boolean powered = fueled && (hooked && boost || burst > 0 || torpedo);
        int ignition = powered ? Math.min(12, old.ignition + 1) : 0;
        double demand = powered && ignition >= 2 ? 1 : 0;
        double pressure = demand + (old.pressure - demand) * StrictMath.exp(-(demand > old.pressure
                ? tune.pressureRise() : tune.pressureFall()));
        if (pressure < .015) pressure = 0;

        Vec3 look = Vec3.directionFromRotation(input.pitch, input.yaw);
        Vec3 forward = Vec3.directionFromRotation(0, input.yaw);
        Vec3 rightward = forward.cross(UP);
        boolean launchEntry = input.grounded && powered && !brake && !dive && old.launch == 0;
        int launch = launchEntry ? 17 : Math.max(0, old.launch - 1);
        double launchY = launchEntry ? position.y : old.launchY;
        boolean launching = launch > 0 && position.y - launchY < 1.9 && !dive && !brake;
        boolean pullingUp = !dive && boost && (old.mode == Mode.DIVE || old.mode == Mode.PULL_UP && old.modeTicks < 8);
        boolean transferred = old.left != null && right != null && old.right == null
                || old.right != null && left != null && old.left == null;

        var l = new Constraint(old.left, left, position, input, tune, 0);
        var r = new Constraint(old.right, right, position, input, tune, 1);
        l.reel(reel, held, fueled, tune);
        r.reel(reel, held, fueled, tune);
        if (left != null && right != null && l.reelVelocity + r.reelVelocity < 0) {
            double minimum = left.end().distanceTo(right.end()) + l.wrapped + r.wrapped - .60;
            double available = Math.max(0, l.length + r.length - minimum);
            double share = Math.min(1, available / -(l.reelVelocity + r.reelVelocity));
            l.limitReel(share);
            r.limitReel(share);
        }
        double winch = Math.min(.42, l.work(tune) + r.work(tune));
        double gravity = Math.clamp(input.gravity, 0, .35);
        double speed = velocity.length();
        Vec3 wall = old.wall;
        boolean kicked = !input.grounded && old.kicked;
        boolean wallRun = tune.wallMovement() && powered && !dive && !brake && !input.grounded
                && old.mode != Mode.STAGGER && wall.lengthSqr() > 0 && speed > .6
                && Math.abs(velocity.dot(wall)) < .38 && old.wallTicks < 12;
        boolean kick = wallRun && !kicked && (input.pressed & GAS_PRESS) != 0;
        if (kick) kicked = true;

        double dragScale = torpedo ? .30 : dive ? .40 : brake ? (boost ? 2.5 : 2.0)
                : !hooked && (old.mode == Mode.SLINGSHOT || old.mode == Mode.SLINGSHOT_RELEASE) ? .44
                : powered ? .55 : hooked ? .75 : 1;
        double thrustBudget = tune.thrust() * (input.apg ? 1.2 : 1);
        double softLimit = torpedo ? 3.1 : dive ? 2.65 : burst > 0 ? 1.9 : right != null && left != null ? 2.35 : 1.82;
        boolean pendulum = hooked && powered && speed > .7 && Math.abs(velocity.y) < .24
                && !brake && !dive && !reel && (l.abovePilot() || r.abovePilot());
        Vec3 acceleration = Vec3.ZERO;
        if (powered) {
            double targetVy = (climb ? tune.climbSpeed() : tune.liftSpeed()) * tune.assist();
            if (launching) targetVy = Math.max(targetVy, .26 * tune.assist());
            if (!climb && tune.groundAssist() && input.clearance < 1.65 && speed > .22)
                targetVy = Math.max(targetVy, (.19 + (1.65 - input.clearance) * .22) * tune.assist());
            double headroom = Math.clamp(input.headroom / .8, 0, 1);
            double lift = Math.clamp(gravity + .52 * (targetVy - velocity.y), 0, tune.lift()) * headroom;
            if (pullingUp) lift = Math.min(tune.lift(), lift * 1.25) * headroom;
            if (dive || torpedo || brake) lift = 0;
            Vec3 direction = dive || torpedo ? look : forward.lerp(look, climb ? .55 : .25);
            if (!dive && !torpedo && direction.y < 0) direction = direction.multiply(1, .25, 1);
            if (burst > 0 && orbit != 0) direction = rightward.scale(orbit).add(forward.scale(climb ? .55 : .15)).normalize();
            if (orbit != 0 && burst == 0 && !brake && !dive && !torpedo)
                direction = direction.add(rightward.scale(orbit * .46)).normalize();
            if (pendulum && velocity.dot(direction) > 0) direction = direction.lerp(velocity.normalize(), .65);
            if (hooked && !dive && !torpedo && !brake) direction = r.tangent(l.tangent(direction));
            if (brake && speed > .03) direction = velocity.scale(-1 / speed);
            double drive = thrustBudget * (brake ? .56 : launching && !climb ? .48 : torpedo ? .95 : .82);
            double speedRatio = speed * speed / (softLimit * softLimit);
            drive /= 1 + speedRatio * speedRatio;
            if (brake) drive = Math.min(drive, speed * .5);
            acceleration = direction.scale(drive).add(0, lift, 0);
            if (wallRun) acceleration = acceleration.add(wall.scale(-.055)).add(0, gravity * .40, 0);
            if (kick) acceleration = wall.scale(.31).add(forward.scale(.08)).add(0, .17, 0);
            acceleration = limit(acceleration, thrustBudget).scale(pressure);
        }
        Vec3 thrust = powered ? old.thrust.add(limit(acceleration.subtract(old.thrust), kick ? .18 : .075)) : Vec3.ZERO;
        if (brake && thrust.dot(velocity) > 0) thrust = Vec3.ZERO;
        if (dive && thrust.y > 0) thrust = thrust.with(net.minecraft.core.Direction.Axis.Y, 0);
        double load = thrust.length() / tune.thrust();
        double rate = Math.min(1.25, load * (velocity.y < -.20 && thrust.y > .08 ? 1.35 : 1.15)) + winch;
        if (burst > 0) rate = Math.max(rate, 1.75 * pressure);
        int fraction = old.fraction;
        int gasUsed = 0;
        if (!input.creative && fueled) {
            long total = fraction + Math.round(rate * input.gasRate * GAS_SCALE);
            long available = (long) gas * GAS_SCALE;
            if (total > available) {
                double share = Math.clamp((available - fraction) / (double) (total - fraction), 0, 1);
                thrust = thrust.scale(share);
                l.limitReel(share);
                r.limitReel(share);
            }
            total = Math.min(total, available);
            gasUsed = (int) (total / GAS_SCALE);
            fraction = (int) (total % GAS_SCALE);
        }

        boolean slingshot = left != null && right != null && reel && boost
                && l.reelVelocity < -.10 && r.reelVelocity < -.10 && l.gap < .35 && r.gap < .35;
        boolean slingshotRelease = !hooked && speed > 1.25 && (old.mode == Mode.SLINGSHOT
                || old.mode == Mode.SLINGSHOT_RELEASE && old.modeTicks < 4);
        Mode mode = torpedo ? Mode.TORPEDO : kick ? Mode.WALL_KICK : wallRun ? Mode.WALL_RUN
                : brake ? Mode.BRAKE : dive ? Mode.DIVE : burst > 0 ? Mode.BURST : pullingUp ? Mode.PULL_UP
                : transferred ? Mode.TRANSFER : slingshot ? Mode.SLINGSHOT : slingshotRelease ? Mode.SLINGSHOT_RELEASE
                : launching && powered ? Mode.LAUNCH
                : pendulum ? Mode.PENDULUM : powered ? Mode.CRUISE : hooked ? Mode.SWING : Mode.FREE;

        double wallImpact = 0, groundImpact = 0;
        boolean grounded = input.grounded;
        Vec3 contactWall = Vec3.ZERO;
        double dt = 1.0 / tune.substeps();
        Vec3 steer = rightward.scale(orbit);
        if (climb && !powered) steer = steer.add(forward.scale(.35)).add(0, .28, 0);
        for (int i = 0; i < tune.substeps(); i++) {
            Vec3 steering = velocity.lengthSqr() < .01 ? Vec3.ZERO : tangent(steer, velocity.normalize()).scale(.024);
            steering = r.tangent(l.tangent(steering));
            Vec3 steered = velocity.add(tangent(steering, velocity.normalize()).scale(dt));
            if (steered.lengthSqr() > 1e-12) velocity = steered.scale(velocity.length() / steered.length());
            velocity = velocity.add(thrust.scale(dt)).add(0, -gravity * dt, 0);
            velocity = velocity.scale(1 / (1 + tune.drag() * dragScale * velocity.length() * dt));
            if (grounded && !powered) {
                double damping = 1 / (1 + input.floorFriction * dt);
                velocity = velocity.multiply(damping, 1, damping);
            }
            velocity = limit(velocity, tune.safetySpeed());
            l.prepare(position, i, dt);
            r.prepare(position, i, dt);
            double reachable = velocity.length() * dt + .08;
            int iterations = l.active() && l.gap < reachable && r.active() && r.gap < reachable ? tune.iterations() : 1;
            for (int j = 0; j < iterations; j++) {
                if ((i + j) % 2 == 0) velocity = r.solve(l.solve(velocity, dt), dt);
                else velocity = l.solve(r.solve(velocity, dt), dt);
            }
            velocity = limit(velocity, tune.safetySpeed());
            Vec3 travel = velocity.scale(dt);
            Vec3 correction = limit(l.correct(travel, dt).add(r.correct(travel, dt)), .14 * dt);
            Vec3 requested = travel.add(correction);
            Vec3 moved = sweep.move(position, requested, velocity);
            position = position.add(moved);
            boolean hitX = Math.abs(requested.x - moved.x) > 1e-6;
            boolean hitY = Math.abs(requested.y - moved.y) > 1e-6;
            boolean hitZ = Math.abs(requested.z - moved.z) > 1e-6;
            grounded = hitY && requested.y < 0;
            double downSpeed = grounded ? Math.max(0, -velocity.y) : 0;
            groundImpact = Math.max(groundImpact, downSpeed);
            if (hitX || hitZ) {
                Vec3 normal = new Vec3(hitX ? -Math.signum(requested.x) : 0, 0, hitZ ? -Math.signum(requested.z) : 0).normalize();
                contactWall = normal;
                wallImpact = Math.max(wallImpact, Math.max(0, -velocity.dot(normal)));
            }
            velocity = velocity.multiply(hitX && velocity.x * requested.x > 0 ? 0 : 1,
                    hitY && velocity.y * requested.y > 0 ? 0 : 1, hitZ && velocity.z * requested.z > 0 ? 0 : 1);
            if (downSpeed > .45 && input.floorRestitution > 0) velocity = velocity.add(0, downSpeed * input.floorRestitution, 0);
            if (hitX || hitZ) velocity = velocity.multiply(.96, 1, .96);
        }
        int impactCooldown = Math.max(0, old.impactCooldown - 1);
        if (impactCooldown == 0 && Math.max(groundImpact, wallImpact) > .65) {
            if (groundImpact >= wallImpact) mode = groundImpact > 1.65 ? Mode.STAGGER : speed > .8 ? Mode.ROLL : Mode.SLIDE;
            else if (wallImpact > 1.2) mode = Mode.STAGGER;
            impactCooldown = 8;
        } else if (grounded && !powered && speed > .45) {
            mode = Mode.SLIDE;
        }
        int coast = hooked || burst > 0 || torpedo ? 8 : grounded ? 0 : Math.max(0, old.coast - 1);
        boolean controlling = hooked || burst > 0 || torpedo || coast > 0;
        int modeTicks = mode == old.mode ? Math.min(60, old.modeTicks + 1) : 0;
        State state = new State(pressure, thrust, fraction, l.finish(position), r.finish(position),
                mode, ignition, burst, cooldown, coast, launch, launchY, contactWall,
                wallRun ? old.wallTicks + 1 : contactWall.lengthSqr() == 0 ? 0 : old.wallTicks, kicked, impactCooldown, modeTicks);
        return new Result(position, velocity, state, gasUsed, grounded, wallImpact, groundImpact, controlling);
    }

    private static final class Constraint {
        final Anchor anchor;
        final Input input;
        final int side, age;
        final double compliance, wrapped, maximum;
        final double previousReel;
        double length, target, reelVelocity, tension, gap, distance;
        Vec3 normal = Vec3.ZERO;

        Constraint(Rope old, Anchor anchor, Vec3 position, Input input, ODMConfig.Advanced tune, int side) {
            this.anchor = anchor;
            this.input = input;
            this.side = side;
            compliance = tune.compliance();
            wrapped = anchor == null ? 0 : anchor.wrappedLength();
            maximum = input.range * 1.35;
            boolean same = old != null && anchor != null && old.anchor.castId == anchor.castId;
            length = same ? old.length : anchor == null ? MIN_LENGTH : Math.clamp(distance(position), MIN_LENGTH, maximum);
            target = length;
            age = same ? Math.min(old.age + 1, 20) : 0;
            previousReel = same ? old.reelVelocity : 0;
            tension = same ? old.tension * .4 : 0;
            gap = anchor == null ? Double.POSITIVE_INFINITY : length - distance(position);
            if (anchor != null) normal = attachment(position, input.yaw, side).subtract(anchor.end()).normalize();
        }

        boolean active() { return anchor != null && normal.lengthSqr() > 0; }
        boolean abovePilot() { return active() && normal.y < -.55; }
        double distance(Vec3 position) { return attachment(position, input.yaw, side).distanceTo(anchor.end()) + wrapped; }

        void reel(boolean enabled, int held, boolean fueled, ODMConfig.Advanced tune) {
            if (anchor == null || !enabled) return;
            boolean left = (held & ORBIT_LEFT) != 0, right = (held & ORBIT_RIGHT) != 0;
            if (left != right && (side == 0 ? !left : !right)) return;
            if ((held & BACK) != 0) {
                reelVelocity = Math.max(0, Math.min(tune.payout(), maximum - length));
            } else if (fueled) {
                double rate = (held & BOOST) != 0 ? tune.powerReel() : tune.reel();
                double speed = gap > .3 ? Math.min(1.25, rate * 2.7) : rate / (1 + tension * 6);
                speed = Math.min(speed, Math.max(0, -previousReel) + .34);
                reelVelocity = -Math.min(Math.max(0, length - Math.max(MIN_LENGTH, wrapped + .4)), speed);
            }
            target = length + reelVelocity;
        }

        double work(ODMConfig.Advanced tune) {
            return reelVelocity < 0 ? .17 * Math.min(1.6, -reelVelocity / tune.reel())
                    * Math.clamp(.45 + tension * 2.5, .45, 1.4) : 0;
        }

        void limitReel(double share) {
            if (reelVelocity >= 0) return;
            reelVelocity *= share;
            target = length + reelVelocity;
        }

        Vec3 tangent(Vec3 vector) {
            return active() && gap < .16 && vector.dot(normal) > 0 ? ODMAdvancedPhysics.tangent(vector, normal) : vector;
        }

        void prepare(Vec3 position, int index, double dt) {
            if (anchor == null) return;
            length += reelVelocity * dt;
            Vec3 anchorAtStep = anchor.end().subtract(anchor.velocity().scale(1 - index * dt));
            Vec3 offset = attachment(position, input.yaw, side).subtract(anchorAtStep);
            distance = offset.length();
            normal = distance < 1e-7 ? Vec3.ZERO : offset.scale(1 / distance);
            gap = length - wrapped - distance;
        }

        Vec3 solve(Vec3 v, double dt) {
            if (!active()) return v;
            Vec3 relative = v.subtract(anchor.velocity());
            double radial = relative.dot(normal);
            double tangentDistanceSq = Math.max(0, relative.lengthSqr() - radial * radial) * dt * dt;
            double radius = distance + Math.max(0, gap);
            double chord = Math.sqrt(Math.max(0, radius * radius - tangentDistanceSq));
            double allowed = (chord - distance) / dt;
            if (gap < .05) allowed += Math.max(-.39, reelVelocity * .68);
            double excess = radial - allowed;
            if (excess <= 0) return v;
            double capture = .40 + Math.min(age, 3) * .20;
            double impulse = Math.min(excess, 1.45) * capture / (1 + compliance / (dt * dt));
            tension = Math.max(tension, impulse);
            Vec3 corrected = relative.subtract(normal.scale(impulse));
            if (reelVelocity >= 0) corrected = limit(corrected, relative.length());
            return corrected.add(anchor.velocity());
        }

        Vec3 correct(Vec3 travel, double dt) {
            if (!active()) return Vec3.ZERO;
            Vec3 radial = normal.scale(distance).add(travel).subtract(anchor.velocity().scale(dt));
            double overshoot = radial.length() + wrapped - length - .035;
            if (overshoot <= 0) return Vec3.ZERO;
            return radial.normalize().scale(-Math.min(.14 * dt, overshoot * Math.min(.55, age * .13)));
        }

        Rope finish(Vec3 position) {
            if (anchor == null) return null;
            double slack = length - distance(position);
            return new Rope(anchor, attachment(position, input.yaw, side), length, target, reelVelocity,
                    slack > .09 ? 0 : tension, Math.max(0, slack), compliance, age);
        }
    }

    private static Vec3 tangent(Vec3 vector, Vec3 normal) {
        return vector.subtract(normal.scale(vector.dot(normal)));
    }

    static Vec3 limit(Vec3 vector, double max) {
        double length = vector.length();
        if (!Double.isFinite(length)) return Vec3.ZERO;
        return length > max ? vector.scale(max / length) : vector;
    }
}
