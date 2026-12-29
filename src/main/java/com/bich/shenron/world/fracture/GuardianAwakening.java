package com.bich.shenron.world.fracture;

/** Presentation offsets on the existing authoritative awakening clock. */
public enum GuardianAwakening {
    SCULK(12, 43, 88, 108, 0x75dad0),
    SOUL(15, 47, 91, 111, 0xe94158),
    VOID(17, 51, 96, 116, 0xc0aee9);

    public static final int DURATION = 168;

    public enum Stage { IDLE, RELIC_ACTIVATION, ENERGY_INFUSION, BODY_TRANSFORMATION, ENERGY_COMPRESSION,
        EXPLOSION, AWAKENED_REVEAL, COMPLETED }

    public final int infusion, transform, compression, burst, color;

    GuardianAwakening(int infusion, int transform, int compression, int burst, int color) {
        this.infusion = infusion;
        this.transform = transform;
        this.compression = compression;
        this.burst = burst;
        this.color = color;
    }

    public static GuardianAwakening forEnergy(RelicEnergy energy) {
        return switch (energy) {
            case ABYSSAL -> SCULK;
            case DESTRUCTION -> SOUL;
            case ETERNITY -> VOID;
        };
    }

    public Stage stage(double age) {
        if (age < 0) return Stage.IDLE;
        if (age < infusion) return Stage.RELIC_ACTIVATION;
        if (age < transform) return Stage.ENERGY_INFUSION;
        if (age < compression) return Stage.BODY_TRANSFORMATION;
        if (age < burst) return Stage.ENERGY_COMPRESSION;
        if (age < reveal()) return Stage.EXPLOSION;
        return age < DURATION ? Stage.AWAKENED_REVEAL : Stage.COMPLETED;
    }

    public static boolean heartbeat(long age) {
        return age == 12 || age == 47 || age == 70 || age == 89 || age == 105 || age == 142;
    }

    public int firstForm() { return transform + 3; }
    /** Leave the entire anticipation and roar on the incoming, fully rigged model. */
    public int materialized() { return transform + 22; }
    public int reveal() { return burst + 9; }

    public double original(double age) {
        return 1 - FractureTimeline.smooth(age, transform + 5, materialized() - 1);
    }

    public double formed(double age) {
        return FractureTimeline.smooth(age, firstForm(), materialized());
    }
}
