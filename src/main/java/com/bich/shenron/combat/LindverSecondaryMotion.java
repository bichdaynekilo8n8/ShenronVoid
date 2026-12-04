package com.bich.shenron.combat;

/** Per-entity render history based on interpolated movement. */
public final class LindverSecondaryMotion {
    public record Sample(boolean airborne, boolean hidden, boolean teleported,
                         double horizontal, double vertical, double bodyYaw,
                         double headYaw, double headPitch) {}

    private boolean initialized;
    private double lastTick, lastYaw, lastSpeed, phase, time;
    private double turn, delayedTurn, pitch, delayedPitch, speed, acceleration;
    private double air, attack, landing, enabled, headYaw, headPitch;

    public void update(double tick, Sample sample) {
        update(tick, sample.airborne, sample.hidden, sample.teleported, false, false,
                sample.horizontal, sample.vertical, sample.bodyYaw, sample.headYaw, sample.headPitch);
    }

    public void update(double tick, boolean airborne, boolean hidden, boolean teleported,
                       boolean attacking, boolean touchingDown, double horizontal, double vertical,
                       double bodyYaw, double lookYaw, double lookPitch) {
        if (!Double.isFinite(tick) || !Double.isFinite(horizontal) || !Double.isFinite(vertical)
                || !Double.isFinite(bodyYaw) || !Double.isFinite(lookYaw) || !Double.isFinite(lookPitch)) {
            initialized = false;
            return;
        }
        double activity = teleported ? 0 : clamp(horizontal / .34, 0, 1);
        if (!initialized || tick < lastTick || tick - lastTick > 10
                || (teleported && tick > lastTick && Math.abs(wrap(bodyYaw - lastYaw)) > 45)) {
            initialized = true;
            lastTick = tick;
            lastYaw = bodyYaw;
            lastSpeed = teleported ? 0 : horizontal;
            turn = delayedTurn = pitch = delayedPitch = acceleration = 0;
            time = tick / 20;
            phase = time * 2.1;
            speed = activity;
            air = airborne ? 1 : 0;
            attack = attacking ? 1 : 0;
            landing = 0;
            enabled = hidden ? 0 : 1;
            headYaw = lookYaw;
            headPitch = lookPitch;
            return;
        }
        double seconds = (tick - lastTick) / 20;
        if (seconds <= 0) return;
        lastTick = tick;
        time = tick / 20;
        double yawRate = teleported ? 0 : clamp(wrap(bodyYaw - lastYaw) / seconds, -240, 240);
        double verticalLean = teleported ? 0 : clamp(-vertical * 33, -8, 8);
        // Distal joints react more slowly and settle after the body stops.
        turn = approach(turn, yawRate * .115, seconds, 11);
        delayedTurn = approach(delayedTurn, yawRate * .115, seconds, 4);
        pitch = approach(pitch, verticalLean, seconds, 10);
        delayedPitch = approach(delayedPitch, verticalLean, seconds, 4);
        speed = approach(speed, activity, seconds, 6);
        acceleration = approach(acceleration, teleported ? 0 : clamp((horizontal - lastSpeed) / seconds, -.95, .95), seconds, 8);
        air = approach(air, airborne ? 1 : 0, seconds, 6);
        attack = approach(attack, attacking ? 1 : 0, seconds, attacking ? 13 : 7);
        landing = approach(landing, touchingDown ? 1 : 0, seconds, touchingDown ? 15 : 5);
        enabled = approach(enabled, hidden ? 0 : 1, seconds, 13);
        headYaw = approach(headYaw, lookYaw, seconds, 13);
        headPitch = approach(headPitch, lookPitch, seconds, 13);
        phase += seconds * (2.1 + activity * (1.9 - .85 * air));
        lastYaw = bodyYaw;
        lastSpeed = teleported ? 0 : horizontal;
    }

    public float tailYaw(int segment) {
        double along = segment / 10.0;
        double swing = Math.sin(phase - segment * .61 + .27 * Math.sin(time * 1.37 - segment * .22));
        double amplitude = (.65 + 1.1 * speed + .65 * air) * (.52 + .68 * along);
        double inertia = mix(turn, delayedTurn, along) * (.134 - .061 * along);
        return limited((swing * amplitude * (1 - .42 * attack) - inertia) * enabled, 5.5);
    }

    public float tailPitch(int segment) {
        double along = segment / 10.0;
        double wave = Math.cos(phase - segment * .61 + .45) * (.23 + .33 * speed + .22 * along);
        double load = mix(pitch, delayedPitch, along) * .16 - .75 * acceleration
                - air * .28 - landing * (1.14 - .7 * along);
        return limited((wave + load) * enabled, 3.8);
    }

    public float tailRoll(int segment) {
        double along = segment / 10.0;
        return limited((.65 * Math.sin(phase - segment * .53 - .9) + .042
                * mix(turn, delayedTurn, along)) * enabled * (.4 + .6 * along), 2.2);
    }

    public float wingPitch(int joint) {
        double breath = Math.sin(time * 2.4 - joint * .46) * (1.05 - .67 * air);
        double load = mix(pitch, delayedPitch, joint / 3.0) * .31 * air
                - (2.4 * speed + 1.5 * acceleration) * (1 - air);
        return limited((breath + load + landing * (4.8 - joint) - attack * 1.25) * enabled, 6);
    }

    public float wingYaw(int joint, int side) {
        double fold = (4.7 * speed + 2 * acceleration) * (1 - air) - landing * (5.3 - joint);
        double turnLag = mix(turn, delayedTurn, joint / 3.0);
        return limited((side * fold * (1 - joint * .16) - turnLag * .115) * enabled, 6);
    }

    public float wingRoll(int joint, int side) {
        double turnLag = mix(turn, delayedTurn, joint / 3.0);
        double ripple = side * Math.sin(time * 2.13 - joint * .62) * (.33 + joint * .23);
        return limited((ripple + turnLag * (.14 + .08 * air)) * enabled, 6.5);
    }

    public float headYaw() { return radians(headYaw); }
    public float headPitch() { return radians(headPitch); }

    private static float limited(double value, double limit) {
        return radians(clamp(value, -limit, limit));
    }

    private static float radians(double degrees) { return (float) Math.toRadians(degrees); }

    private static double approach(double from, double to, double dt, double rate) {
        return from + (to - from) * -Math.expm1(-rate * dt);
    }

    private static double mix(double from, double to, double weight) {
        return from + (to - from) * weight;
    }

    private static double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }

    private static double wrap(double degrees) {
        degrees %= 360;
        return degrees >= 180 ? degrees - 360 : degrees < -180 ? degrees + 360 : degrees;
    }
}
