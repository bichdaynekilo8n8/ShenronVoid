package com.bich.shenron.combat;

/** Profiles for the surface motion, expressed in ticks after blade contact. */
public final class EarthshatterWave {
    public static final int RADIUS = 14;
    public static final int DURATION = 45;

    public enum Profile {
        NATIVE(RADIUS, 1), SOVEREIGN(24, 1.5);

        private final int radius;
        private final double lift;

        Profile(int radius, double lift) {
            this.radius = radius;
            this.lift = lift;
        }

        public int radius() { return radius; }
    }

    private EarthshatterWave() { }

    public static double height(double age, double distance, double variation) {
        return height(Profile.NATIVE, age, distance, variation);
    }

    public static double height(Profile profile, double age, double distance, double variation) {
        if (age <= 0 || age >= DURATION || distance > profile.radius) return 0;
        double radius = distance / profile.radius;
        double riseAt = 5 + 8 * radius;
        double settleAt = 25 + 9 * (1 - radius);
        double remaining = 1 - ShenronSwordRules.between(age, settleAt, settleAt + 11);
        double amplitude = (.32 + 1.57 * Math.pow(1 - radius, 1.35)) * (.9 + .15 * variation);
        double lift = ShenronSwordRules.between(age, riseAt, riseAt + 3.5);
        double pulse = Math.sin((age - 15) * 1.45 - distance * .86 + variation * 2)
                * ShenronSwordRules.between(age, 15, 18) * (1 - ShenronSwordRules.between(age, 19, 28));
        double impact = .22 * (1 - ShenronSwordRules.between(distance, .4, 2.6))
                * ShenronSwordRules.between(age, 0, 1.2) * (1 - ShenronSwordRules.between(age, 2, 5));
        return profile.lift * (impact + amplitude * lift * remaining * (1 + .095 * pulse));
    }

    public static double tilt(double age, double height, double variation) {
        return Math.min(.14, height * .2) * (1 - ShenronSwordRules.between(age, 25, 43))
                * Math.sin(age * .61 + variation * 8);
    }
}
