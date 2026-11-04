package com.bich.shenron.combat;

/** Presentation only. Per-entity state; no world writes, movement, skill clocks or client imports. */
public final class LindverSecondaryMotion {
    public record Sample(boolean airborne, boolean hidden, boolean teleported,
                         double horizontal, double vertical, double bodyYaw,
                         double headYaw, double headPitch) {}
    private boolean initialized;
    private double lastTick, lastYaw, time, turn, pitch, amplitude, air, enabled;
    private double headYaw, headPitch;

    public void update(double tick, Sample sample) {
        if (!Double.isFinite(tick) || !finite(sample)) { initialized = false; return; }
        if (!initialized || tick < lastTick) {
            initialized = true; lastTick = tick; lastYaw = sample.bodyYaw;
            time = tick / 20.0; turn = pitch = 0;
            air = sample.airborne ? 1 : 0;
            amplitude = sample.airborne ? 2.6 : .9;
            enabled = sample.hidden ? 0 : 1;
            headYaw = sample.headYaw; headPitch = sample.headPitch;
            return;
        }
        double seconds = (tick - lastTick) / 20.0;
        if (seconds <= 0) return; // extra render passes must not advance inertia
        lastTick = tick; time = tick / 20.0;
        double yawDelta = wrap(sample.bodyYaw - lastYaw);
        lastYaw = sample.bodyYaw;
        boolean discontinuity = sample.teleported || seconds > .5;
        double yawRate = discontinuity ? 0 : clamp(yawDelta / seconds, -160, 160);
        if (discontinuity) { turn = 0; pitch = 0; }
        // Exponential response uses elapsed render time, not a fraction once per frame.
        turn = approach(turn, yawRate * .085, seconds, 7);
        pitch = approach(pitch, discontinuity ? 0 : clamp(-sample.vertical * 42, -10, 10), seconds, 6);
        air = approach(air, sample.airborne ? 1 : 0, seconds, 6);
        enabled = approach(enabled, sample.hidden ? 0 : 1, seconds, 13);
        double activity = clamp(sample.horizontal / .3, 0, 1);
        amplitude = approach(amplitude, sample.airborne ? 2.6 : .9 + activity * 1.15, seconds, 5);
        headYaw = approach(headYaw, sample.headYaw, seconds, 13);
        headPitch = approach(headPitch, sample.headPitch, seconds, 13);
    }

    /** Additive local joints spread a delayed wave down all eleven authored tail segments. */
    public float tailYaw(int segment) {
        double weight = (11 - segment) / 66.0;
        double wave = Math.sin(time * 2.45 - segment * .62) * amplitude * (.42 + segment * .065);
        return radians((wave - turn * weight) * enabled);
    }
    public float tailPitch(int segment) {
        double weight = (11 - segment) / 66.0;
        double wave = Math.cos(time * 2.45 - segment * .62) * amplitude * .26;
        return radians((wave + (pitch - air * 5) * weight) * enabled);
    }
    public float headYaw() { return radians(headYaw); }
    public float headPitch() { return radians(headPitch); }
    private static float radians(double degrees) { return (float) Math.toRadians(degrees); }
    private static double approach(double from, double to, double dt, double rate) {
        return from + (to - from) * -Math.expm1(-rate * dt);
    }
    private static double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }
    private static double wrap(double degrees) {
        degrees %= 360;
        return degrees >= 180 ? degrees - 360 : degrees < -180 ? degrees + 360 : degrees;
    }
    private static boolean finite(Sample sample) {
        return Double.isFinite(sample.horizontal) && Double.isFinite(sample.vertical)
                && Double.isFinite(sample.bodyYaw) && Double.isFinite(sample.headYaw)
                && Double.isFinite(sample.headPitch);
    }
}
