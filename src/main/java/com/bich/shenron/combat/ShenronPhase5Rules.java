package com.bich.shenron.combat;

/** Numbered Phase-5 inheritance. Points are base selection weights, never damage. */
public final class ShenronPhase5Rules {
    private ShenronPhase5Rules() {}

    /** Stable player-facing IDs; #4 is deliberately not inherited in Phase 5. */
    private static final String[] NUMBERED = {
            "inherited_slash", "inherited_heal", "sky_lasers", "",
            "giant_sword", "area_curse", "throat_grab", "phase3_clones",
            "tornado_field", "black_hole", "air_slash_barrage", "giant_arrow",
            "radial_slash", "reflect_shield", "phase3_beam", "absorption_punish",
            "void_orb", "injury_punch", "lindver_shadow", "giant_shadow",
            "lindver_shadow_ultimate", "absolute_annihilation", "temporal_dominion",
            "thunderstorm", "phase5_mirror", "meteor_shower", "shield_restoration",
            "random_teleport", "orbital_shields", "temporal_domain", "warden_summon",
            "abyss_scythe", "celestial_annihilation", "absolute_command",
            "abyss_vortex", "reality_inversion"
    };

    public static String[] commandNames() { return NUMBERED.clone(); }

    public static String commandForId(int number) {
        if (number < 1 || number > NUMBERED.length) return null;
        String name = NUMBERED[number - 1];
        return name.isEmpty() ? null : name;
    }

    public static boolean sameMirrorSkill(String requested, String activeOrQueued) {
        return requested != null && (requested.equals(activeOrQueued)
                || ("QUEUED_" + requested).equals(activeOrQueued));
    }

    public static final int DURATION = 400;
    public static final int FAREWELL_END = 60;
    public static final int MATERIALIZE_END = 100;
    public static final int CORE_END = 160;
    public static final int ARMOR_END = 220;
    public static final int ASCENT_END = 300;
    public static final int RELEASE = 380;
    public static final double ASCENT_HEIGHT = 3.6D;
    // Diameter 64 blocks: this is a visual envelope, never an attack radius.
    public static final double WAVE_RADIUS = 32.0D;

    /** C2 continuous easing: zero velocity AND acceleration at both ends. */
    public static float smooth(float value) {
        float x = Math.max(0.0F, Math.min(1.0F, value));
        return x * x * x * (x * (x * 6.0F - 15.0F) + 10.0F);
    }

    public static float between(float tick, float start, float end) {
        return smooth((tick - start) / (end - start));
    }

    public static double elevation(float tick) {
        // Stand up before ascending. Horizontal position remains anchored.
        return ASCENT_HEIGHT * between(tick, 244, ASCENT_END);
    }

    public static float compression(float tick) {
        return between(tick, ASCENT_END, RELEASE);
    }

    public static float corePulse(float tick) {
        double beat = (tick - MATERIALIZE_END) * Math.PI * 2.0D / 26.0D;
        double main = Math.pow(Math.max(0.0D, Math.sin(beat)), 10.0D);
        double echo = .42D * Math.pow(Math.max(0.0D, Math.sin(beat - .9D)), 16.0D);
        return between(tick, 96, 112) * (float) (.35D + .45D * main + .20D * echo);
    }

    /** Lock order uses real armor bones already present on the existing rig. */
    public static int armorOrder(String bone) {
        return switch (bone) {
            case "void_armor_right_greave" -> 0;
            case "void_armor_left_greave" -> 1;
            case "void_armor_waist" -> 2;
            case "void_armor_chest" -> 3;
            case "void_armor_back" -> 4;
            case "void_armor_right_gauntlet" -> 5;
            case "void_armor_left_gauntlet" -> 6;
            case "void_armor_right_pauldron" -> 7;
            case "void_armor_left_pauldron" -> 8;
            case "void_armor_crown" -> 9;
            case "void_armor_crest" -> 10;
            default -> -1;
        };
    }

    public static float armorAssembly(String bone, float tick) {
        int order = armorOrder(bone);
        return order < 0 ? 1.0F : between(tick, 160 + order * 4, 178 + order * 4);
    }

    public static int skillWeight(String skill) {
        return switch (skill) {
            case "INHERITED_SLASH" -> 3000;       // 1
            case "INHERITED_HEAL" -> 70;          // 2
            case "SKY_LASERS" -> 400;             // 3
            // 4: original Phase-2 shadows intentionally not inherited.
            case "GIANT_SWORD" -> 80;            // 5
            case "AREA_CURSE" -> 200;             // 6
            case "THROAT_GRAB" -> 600;            // 7
            case "PHASE3_CLONES" -> 400;          // 8
            case "TORNADO_FIELD" -> 300;          // 9
            case "BLACK_HOLE" -> 200;             // 10
            case "AIR_SLASH_BARRAGE" -> 1000;     // 11
            case "GIANT_ARROW" -> 500;            // 12
            case "RADIAL_SLASH" -> 600;           // 13
            case "REFLECT_SHIELD" -> 780;         // 14
            case "PHASE3_BEAM" -> 200;            // 15
            case "ABSORPTION_PUNISH" -> 800;      // 16
            case "VOID_ORB" -> 500;               // 17
            case "INJURY_PUNCH" -> 890;           // 18
            case "LINDVER_SHADOW" -> 880;         // 19
            case "GIANT_SHADOW" -> 200;           // 20
            case "LINDVER_SHADOW_ULTIMATE" -> 50;  // 21
            case "ABSOLUTE_ANNIHILATION" -> 20; // 22
            case "TEMPORAL_DOMINION" -> 700;    // 23
            case "THUNDERSTORM" -> 300;         // 24
            case "PHASE5_MIRROR" -> 100;         // 25
            case "METEOR_SHOWER" -> 400;        // 26
            case "SHIELD_RESTORATION" -> 24;    // 27
            case "RANDOM_TELEPORT" -> 1000;     // 28
            case "ORBITAL_SHIELDS" -> 500;      // 29
            case "TEMPORAL_DOMAIN" -> 100;      // 30
            case "WARDEN_SUMMON" -> 200;       // 31
            case "ABYSS_SCYTHE" -> 333;         // 32
            case "CELESTIAL_ANNIHILATION" -> 1; // 33
            case "ABSOLUTE_COMMAND" -> 500;      // 34
            case "ABYSS_VORTEX" -> 440;          // 35
            case "REALITY_INVERSION" -> 367;      // 36
            default -> 0;
        };
    }

    public static float materializationOpacity(float tick) {
        return between(tick, FAREWELL_END, MATERIALIZE_END);
    }

    public static float farewellOpacity(float tick) {
        return 1.0F - between(tick, 32, FAREWELL_END);
    }
}
