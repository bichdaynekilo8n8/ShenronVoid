package com.bich.shenron.odm;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;

final class ODMFlightPhysics {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final double THRUST_DRAG = 0.98;

    private ODMFlightPhysics() {}

    record State(double boost, double up, int dualTicks, Vec3 momentum, int coastAge, Vec3 ropeAnchor,
                 double ropeLength, int gasTicks, boolean perching) {
        static final State EMPTY = new State(0, 0, -1, Vec3.ZERO, -1, null, 0, 0, false);

        boolean coasting(ODMConfig.Tuning tune) {
            return coastAge >= 0 && coastAge * 50L < tune.momentumPreserveTime();
        }

        State grounded() {
            return new State(0, up, -1, Vec3.ZERO, -1, null, 0, gasTicks, perching);
        }
    }

    record Input(int held, float strafe, float forward, float yaw, boolean sprinting, boolean grounded,
                 boolean realistic, boolean apg, boolean creative) {}
    record Step(Vec3 velocity, State state, int gasUsed, boolean exhausted, boolean boosting, int orbit, boolean climbing) {}
    record Rope(Vec3 velocity, double length) {}

    static Step step(State old, Vec3 feet, Vec3 incoming, Vec3 left, Vec3 right, Input input, int gas, ODMConfig.Tuning tune) {
        Vec3 velocity = finite(incoming);
        if (left == null && right == null) return coast(old, velocity, input.grounded, tune);

        boolean dual = left != null && right != null;
        Vec3 target = dual ? left.add(right).scale(0.5) : left != null ? left : right;
        boolean boosting = (input.held & BOOST) != 0;
        boolean ropeMode = input.realistic && !boosting;
        boolean orbitLeft = !ropeMode && (input.held & ORBIT_LEFT) != 0;
        boolean orbitRight = !ropeMode && (input.held & ORBIT_RIGHT) != 0;
        boolean climbing = input.realistic && boosting && (input.held & CLIMB) != 0 && !input.grounded;
        boolean orbiting = orbitLeft || orbitRight || climbing;
        double up = Math.clamp(old.up + (climbing ? 0.2 : -0.2), 0, 1);
        double boost = Math.clamp(old.boost + (boosting ? tune.boostRampRate() : -tune.boostDecayRate()), 0, 1);
        int dualTicks = dual ? Math.min(old.dualTicks + 1, Integer.MAX_VALUE - 1) : -1;
        boolean perching = !boosting && !orbiting && !input.grounded && velocity.length() < (old.perching ? 0.30 : 0.08);
        int gasTicks = perching || ropeMode ? 0 : old.gasTicks + 1;
        int gasUsed = 0;
        if (gasTicks >= tune.gasTickInterval()) {
            gasTicks = 0;
            if (!input.creative) gasUsed = Math.min(gas, boosting ? tune.gasConsumptionBoost() : tune.gasConsumptionNormal());
        }
        int orbit = orbitRight ? 1 : orbitLeft ? -1 : 0;
        if (!input.creative && gas - gasUsed <= 0) {
            State coast = new State(0, 0, -1, old.momentum, old.coastAge, null, 0, 0, false);
            return new Step(velocity, coast, gasUsed, true, false, 0, false);
        }

        Vec3 direction = target.subtract(feet).normalize();
        double orbitSpeed = tune.baseOrbitSpeed() * (dual ? orbiting ? 1.5 : tune.dualHookOrbitMultiplier() : 1);
        double pullSpeed = dual ? tune.basePullSpeed() * tune.dualHookPullMultiplier() : tune.basePullSpeed();
        if (boost > 0.01) {
            orbitSpeed *= 1 + (tune.boostOrbitMultiplier() - 1) * boost;
            pullSpeed *= 1 + ((dual ? tune.dualHookBoostPullMultiplier() : tune.boostPullMultiplier()) - 1) * boost;
        }
        if (!dual && orbiting) pullSpeed = orbitSpeed * tune.orbitPullMultiplier();
        if (input.apg && boost > 0.01) {
            pullSpeed *= 1.2;
            orbitSpeed *= 1.2;
        }
        Vec3 pull = direction.scale(pullSpeed);
        if (feet.y < target.y) pull = pull.add(0, tune.upwardLift() * (boost > 0.01 ? 1 + boost : 1), 0);
        Vec3 tangent = direction.cross(UP).normalize();
        if (tangent.lengthSqr() < 0.01) tangent = direction.cross(EAST).normalize();
        Vec3 orbitForce = tangent.scale(orbitLeft ? -orbitSpeed : orbitRight ? orbitSpeed : 0);
        if (up > 0) {
            Vec3 climbForce = UP.subtract(direction.scale(direction.y)).scale(orbitSpeed * up);
            orbitForce = orbitForce.add(climbForce);
            if (orbitForce.length() > orbitSpeed) orbitForce = orbitForce.normalize().scale(orbitSpeed);
        }

        Vec3 next;
        double length = feet.distanceTo(target);
        if (ropeMode) {
            Vec3 beforeConstraint = input.grounded ? velocity : new Vec3(velocity.x / 0.91, velocity.y / 0.98,
                    velocity.z / 0.91).scale(RealisticODM.ROPE_SWING_DAMPING);
            Rope rope = constrain(feet, target, beforeConstraint, old.ropeAnchor, old.ropeLength);
            next = input.grounded ? rope.velocity : rope.velocity.subtract(airSteering(input));
            length = rope.length;
        } else if (old.dualTicks >= 0 && !dual) {
            next = (old.coastAge >= 0 ? old.momentum : velocity).scale(THRUST_DRAG).add(pull.scale(0.3)).add(orbitForce);
        } else if (dualTicks == 0) {
            next = velocity.scale(THRUST_DRAG).add(orbitForce);
        } else if (dual && !orbiting) {
            Vec3 normal = velocity.scale(THRUST_DRAG).add(pull);
            Vec3 direct = direction.scale(Math.max(0, velocity.dot(direction))).scale(THRUST_DRAG).add(pull);
            next = normal.lerp(direct, Math.min(1, dualTicks * 50.0 / tune.dualHookEaseTime()));
        } else {
            next = velocity.scale(THRUST_DRAG).add(pull).add(orbitForce);
        }

        double speed = next.length();
        if (!input.grounded && !boosting && !orbiting && !ropeMode && speed < 0.3) {
            next = next.multiply(1, 0.3 + 0.7 * (speed / 0.3), 1);
        }
        speed = next.length();
        if (input.realistic && speed > 1.0e-4) {
            double coefficient = ropeMode ? RealisticODM.ROPE_DRAG_COEFF : RealisticODM.DRAG_COEFF;
            next = next.scale(1 / (1 + coefficient * speed));
        }
        next = finite(next);
        State state = new State(input.grounded ? 0 : boost, up, dualTicks, input.grounded ? Vec3.ZERO : next,
                input.grounded ? -1 : 0, target, length, gasTicks, perching);
        return new Step(next, state, gasUsed, false, boosting, orbit, climbing);
    }

    private static Step coast(State old, Vec3 velocity, boolean grounded, ODMConfig.Tuning tune) {
        if (grounded || !old.coasting(tune)) {
            State idle = grounded ? old.grounded()
                    : new State(old.boost, old.up, -1, Vec3.ZERO, -1, null, 0, old.gasTicks, old.perching);
            return new Step(velocity, idle, 0, false, false, 0, false);
        }
        double blend = 1 - old.coastAge * 50.0 / tune.momentumPreserveTime();
        Vec3 next = velocity.add(old.momentum.x * blend * 0.02, 0, old.momentum.z * blend * 0.02);
        State state = new State(old.boost, old.up, -1, old.momentum, old.coastAge + 1, null, 0, old.gasTicks, old.perching);
        return new Step(finite(next), state, 0, false, false, 0, false);
    }

    static Vec3 airSteering(Input input) {
        Vec3 intent = new Vec3(input.strafe, 0, input.forward);
        double squared = intent.lengthSqr();
        if (squared < 1e-7) return Vec3.ZERO;
        Vec3 delta = (squared > 1 ? intent.normalize() : intent).scale(input.sprinting ? 0.026F : 0.02F);
        float angle = input.yaw * Mth.DEG_TO_RAD;
        float cos = Mth.cos(angle), sin = Mth.sin(angle);
        return new Vec3(delta.x * cos - delta.z * sin, 0, delta.z * cos + delta.x * sin);
    }

    static Rope constrain(Vec3 feet, Vec3 anchor, Vec3 velocity, Vec3 previousAnchor, double length) {
        Vec3 offset = feet.subtract(anchor);
        double distance = offset.length();
        if (distance < 0.001) return new Rope(velocity, length);
        if (previousAnchor == null || previousAnchor.distanceToSqr(anchor) > 9) length = distance;
        length = Math.max(RealisticODM.ROPE_MIN_LENGTH, Math.min(length, distance));
        Vec3 outward = offset.scale(1 / distance);
        double radialSpeed = velocity.dot(outward);
        if (radialSpeed > 0 && feet.add(velocity).distanceTo(anchor) > length) {
            velocity = velocity.subtract(outward.scale(radialSpeed));
        }
        double stretch = distance - length;
        if (stretch > 0) velocity = velocity.subtract(outward.scale(Math.min(stretch, 0.5) * RealisticODM.ROPE_STIFFNESS));
        return new Rope(velocity, length);
    }

    static Vec3 finite(Vec3 velocity) {
        return Double.isFinite(velocity.lengthSqr()) ? velocity : Vec3.ZERO;
    }
}
