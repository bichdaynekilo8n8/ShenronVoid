package com.bich.shenron.world.fracture;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

public final class PhenomenonRules {
    public static final int STABILIZATION_TICKS = 7200;
    public static final int MAX_EVENTS = 4;
    public static final int MAX_POINTS = 15;
    public static final int SIGNATURE_CUTOFF = 4800;
    private static final float[] SCALE = {1, 1.3F, 1.7F, 2.2F};

    public enum Realm {
        OVERWORLD(Level.OVERWORLD, new int[]{20, 40, 65, 100}, new int[]{35, 60, 20, 40, 12, 25, 5, 15}, 1),
        NETHER(Level.NETHER, new int[]{20, 40, 65, 100}, new int[]{30, 50, 15, 35, 10, 20, 4, 12}, 1.04F),
        END(Level.END, new int[]{20, 40, 65, 100}, new int[]{20, 40, 12, 25, 8, 18, 3, 10}, 1.20F);

        private final ResourceKey<Level> key;
        private final int[] intensity;
        private final int[] gaps;
        public final float scale;

        Realm(ResourceKey<Level> key, int[] intensity, int[] gaps, float scale) {
            this.key = key;
            this.intensity = intensity;
            this.gaps = gaps;
            this.scale = scale;
        }

        public ResourceKey<Level> key() { return key; }

        public static Realm of(ResourceKey<Level> key) {
            if (key == Level.OVERWORLD) return OVERWORLD;
            if (key == Level.NETHER) return NETHER;
            if (key == Level.END) return END;
            return null;
        }

        public float intensity(int stage) { return intensity[stage] / 100F; }

        public int gap(int stage, RandomSource random) { return roll(gaps, stage, random) * 20; }
    }

    private PhenomenonRules() { }

    public static int stage(int mask) { return Integer.bitCount(mask & RelicEnergy.ALL); }

    public static float scale(Realm realm, int stage) { return Math.min(2.64F, SCALE[stage] * realm.scale); }

    public static double eclipseVisibility(double time, float rain) {
        return FractureTimeline.smooth(Math.abs(Math.cos(time * Math.TAU)), .09, .35) * (1 - FractureTimeline.smooth(rain, .4, .75));
    }

    static int roll(int[] ranges, int stage, RandomSource random) {
        int low = ranges[2 * stage], high = ranges[2 * stage + 1];
        return low + random.nextInt(high - low + 1);
    }

    public static float stabilityFactor(double elapsed) {
        if (elapsed < 0) return 1;
        if (elapsed < 1200) return lerp(elapsed / 1200, 1, .65);
        if (elapsed < 2400) return lerp((elapsed - 1200) / 1200, .65, .35);
        if (elapsed < 4800) return lerp((elapsed - 2400) / 2400, .35, .10);
        return lerp(Math.min(1, (elapsed - 4800) / 2400), .10, 0);
    }

    private static float lerp(double t, double a, double b) { return (float) (a + (b - a) * t); }
}
