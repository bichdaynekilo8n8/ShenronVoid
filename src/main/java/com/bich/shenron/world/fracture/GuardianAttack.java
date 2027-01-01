package com.bich.shenron.world.fracture;

/** The same tick schedule drives server hits and client presentation. */
public enum GuardianAttack {
    IDLE(0, 0, 0, 0, 0, 0), PHASE(0, 36, 12, 0, 0, 0), STAGGER(0, 28, 9, 0, 0, 0),
    LASER(60, 141, 0, 300, 128, 5), CHARGE(20, 61, 0, 80, 128, 40),
    BARRAGE(60, 60, 31, 1200, 128, 24), SKULLS(40, 1, 0, 20, 30, 22),
    POSSESSION(30, 70, 12, 360, 64, 0), LIGHTNING(30, 1, 0, 480, 32, 24),
    SWIPE(12, 15, 13, 0, 5.5, 28), ROAR(18, 1, 21, 300, 8, 14),
    SLAM(24, 16, 10, 200, 9, 24), SONIC(32, 1, 12, 120, 26, 24),
    SPIKES(14, 20, 11, 160, 18, 16), LEAP(10, 19, 30, 260, 18, 24),
    ECHO(20, 25, 5, 260, 24, 20), SEIZE(10, 31, 19, 240, 6, 28),
    BURROW(25, 86, 40, 350, 24, 22), GRASP(12, 23, 25, 300, 24, 5),
    HARVEST(10, 66, 9, 380, 24, 14), SHRIEKER(16, 1, 23, 700, 22, 14),
    SPAWN(25, 1, 24, 0, 19, 0), SOUL_BEAM(30, 76, 14, 500, 26, 10),
    ABYSSAL_REND(16, 20, 12, 140, 9, 22), SCULK_FISSURE(22, 20, 14, 240, 20, 18),
    SONIC_BARRAGE(26, 36, 16, 300, 26, 12), GRAVE_ENCLOSURE(26, 80, 12, 400, 22, 14),
    RESONANCE_CASCADE(30, 46, 16, 440, 24, 14), HEART_OF_THE_ABYSS(70, 50, 45, 0, 24, 18),
    TRIPLE_DEATH_RAY(46, 29, 16, 330, 52, 10),
    SOUL_IMPLOSION(39, 1, 17, 265, 38, 15),
    SKULL_CONSTELLATION(44, 27, 16, 310, 42, 14),
    PHANTOM_RUSH(32, 29, 18, 235, 40, 17),
    DEATH_ZONE(43, 69, 15, 370, 42, 8),
    SOUL_REAPER(47, 1, 18, 580, 50, 0),
    NECROTIC_COMMAND(28, 1, 12, 265, 48, 0),
    APOCALYPSE(70, 65, 30, 1200, 52, 19);

    public boolean abyssalTechnique() { return ordinal() >= ABYSSAL_REND.ordinal() && ordinal() <= HEART_OF_THE_ABYSS.ordinal(); }

    public boolean witherTechnique() { return ordinal() >= TRIPLE_DEATH_RAY.ordinal(); }

    int witherMinimumPhase() {
        return switch (this) {
            case APOCALYPSE, SOUL_REAPER, TRIPLE_DEATH_RAY -> 3;
            case CHARGE, SOUL_IMPLOSION, SKULL_CONSTELLATION, PHANTOM_RUSH, DEATH_ZONE, NECROTIC_COMMAND -> 2;
            default -> 1;
        };
    }

    public int abyssalMinimumPhase() {
        return switch (this) {
            case ECHO, SEIZE, BURROW, GRASP, HARVEST, SHRIEKER, SCULK_FISSURE, SONIC_BARRAGE, GRAVE_ENCLOSURE -> 2;
            case SOUL_BEAM, RESONANCE_CASCADE, HEART_OF_THE_ABYSS -> 3;
            default -> 1;
        };
    }

    public final int windup, execution, recovery, cooldown;
    public final double range, damage;

    GuardianAttack(int windup, int execution, int recovery, int cooldown, double range, double damage) {
        this.windup = windup;
        this.execution = execution;
        this.recovery = recovery;
        this.cooldown = cooldown;
        this.range = range;
        this.damage = damage;
    }

    public int total() { return windup + execution + recovery; }
    // Warden uses its own shorter stagger animation.
    public int witherDuration() { return this == STAGGER ? 80 : total(); }
    public boolean firing(long age) { return age >= windup && age < windup + execution; }
    public boolean beam() { return this == LASER || this == SOUL_BEAM; }
    public double beamRadius() {
        return switch (this) {
            case SOUL_BEAM -> 1.3;
            case LASER -> .62;
            default -> 0;
        };
    }
}
