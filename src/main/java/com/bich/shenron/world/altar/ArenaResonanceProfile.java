package com.bich.shenron.world.altar;

import java.util.HashMap;
import java.util.Map;

/** Authored arena glyphs and their scale. These dimensions never feed the combat system. */
public enum ArenaResonanceProfile {
    INHERITED_SLASH(Form.CRESCENT, 0xBE73FF, 7, 1, 15),
    INHERITED_HEAL(Form.LATTICE, 0xB0FFD4, 5, 4, 22),
    SKY_LASERS(Form.STORM, 0xBD86FF, 4, 3, 18),
    SHADOW_CLONES(Form.GATES, 0x8262C8, 6, 2, 23),
    GIANT_SWORD(Form.FAULT, 0xCC9BFF, 15, 7, 43),
    AREA_CURSE(Form.SEAL, 0xE055AC, 13, 6, 28),
    THROAT_GRAB(Form.CHAINS, 0xAA66DB, 4, 3, 23),
    PHASE3_CLONES(Form.GATES, 0x54CD99, 8, 4, 29),
    TORNADO_FIELD(Form.SPIRAL, 0x5ADCF2, 5, 3, 28),
    BLACK_HOLE(Form.IMPLOSION, 0xAB65FA, 8, 5, 35),
    AIR_SLASH_BARRAGE(Form.CRESCENT, 0xAADFFF, 8, 4, 15),
    GIANT_ARROW(Form.LANCE, 0xFFE6AF, 7, 3, 28),
    RADIAL_SLASH(Form.CRESCENT, 0xE4C7FF, 11, 8, 22),
    REFLECT_SHIELD(Form.FACETS, 0xE1ECFF, 5, 6, 23),
    PHASE3_BEAM(Form.LANCE, 0xBC93FF, 4, 2, 17),
    ABSORPTION_PUNISH(Form.SEAL, 0xCB578C, 4, 3, 18),
    VOID_ORB(Form.IMPLOSION, 0x7853E9, 5, 2, 25),
    INJURY_PUNCH(Form.FAULT, 0xFF7BCA, 8, 4, 27),
    LINDVER_SHADOW(Form.GATES, 0x88B7FF, 7, 3, 27),
    GIANT_SHADOW(Form.FAULT, 0x8566CA, 12, 5, 36),
    LINDVER_SHADOW_ULTIMATE(Form.STORM, 0x8ED9FF, 11, 6, 35),
    ABSOLUTE_ANNIHILATION(Form.IMPLOSION, 0xF5BBFF, 21, 8, 50),
    TEMPORAL_DOMINION(Form.CLOCK, 0xE4C487, 8, 12, 24),
    THUNDERSTORM(Form.STORM, 0xBAC7FF, 7, 5, 27),
    PHASE5_MIRROR(Form.FACETS, 0xE4BAFF, 7, 2, 32),
    METEOR_SHOWER(Form.FAULT, 0xDC78FF, 6, 3, 24),
    SHIELD_RESTORATION(Form.LATTICE, 0x78D8FF, 7, 6, 28),
    RANDOM_TELEPORT(Form.GATES, 0xCF8DFF, 4, 2, 17),
    ORBITAL_SHIELDS(Form.FACETS, 0xA4BCFF, 9, 4, 30),
    TEMPORAL_DOMAIN(Form.CLOCK, 0xAEB9FF, 20, 8, 41),
    WARDEN_SUMMON(Form.GATES, 0x4099A8, 9, 5, 30),
    ABYSS_SCYTHE(Form.CRESCENT, 0xDF9DFF, 20, 2, 25),
    CELESTIAL_ANNIHILATION(Form.SKY_RIFT, 0xE2BAFF, 30, 8, 58),
    ABSOLUTE_COMMAND(Form.CHAINS, 0xD68BFF, 14, 6, 35),
    ABYSS_VORTEX(Form.SPIRAL, 0xAA5DFF, 10, 5, 32),
    REALITY_INVERSION(Form.SKY_RIFT, 0x9EC4FF, 15, 5, 37),

    // Other native actions, including the original Phase 1 kit.
    VOID_TELEPORT(Form.GATES, 0xAF79EF, 5, 3, 17),
    VOID_GRASP(Form.SPIRAL, 0xA072F4, 7, 2, 21),
    DARK_METEOR(Form.FAULT, 0xDA83D1, 5, 5, 22),
    ABYSS_NOVA(Form.FAULT, 0xA991FF, 9, 6, 25),
    COUNTER_BURST(Form.FACETS, 0xCD96F5, 6, 5, 20),
    PHASE_ONE_ULTIMATE(Form.SKY_RIFT, 0xAE79FF, 12, 3, 34),
    VOID_SLASH(Form.CRESCENT, 0xB1A2FF, 4, 1, 14),
    PHASE_ONE_ORBS(Form.IMPLOSION, 0x8965CD, 4, 4, 21),

    LINDVER_POWER_BUFF(Form.LATTICE, 0xE2B6FF, 6, 5, 24),
    LINDVER_AIR_SLASH(Form.CRESCENT, 0x6ED6FF, 6, 2, 16),
    LINDVER_DRAGON_VOLLEY(Form.LANCE, 0xA4B2F1, 7, 5, 20),
    LINDVER_SHADOW_CHAIN(Form.CHAINS, 0x8096DF, 10, 5, 30),
    LINDVER_SWORD_STORM(Form.STORM, 0xA8DAFF, 12, 7, 32),
    LINDVER_FALLING_SWORD(Form.FAULT, 0x6ABFFF, 10, 6, 31),
    LINDVER_DIVE_SLAM(Form.FAULT, 0x99C7FF, 11, 8, 36),
    LINDVER_CLAW_FRENZY(Form.CRESCENT, 0x899AFF, 6, 3, 20),
    LINDVER_SHADOW_TRAP(Form.SEAL, 0x7F72D3, 5, 5, 29),
    LINDVER_HOMING_BARRAGE(Form.SPIRAL, 0x6FA8FF, 8, 4, 23),
    LINDVER_IMPALE(Form.CHAINS, 0xAFBBFF, 5, 2, 24),
    LINDVER_AERIAL_ASSAULT(Form.LANCE, 0x9AE2FF, 9, 6, 27),
    LINDVER_ENDER_DRAGON_SHADOW(Form.SKY_RIFT, 0x8972D8, 17, 4, 36),
    LINDVER_ULTIMATE_LASER(Form.LANCE, 0xCBEAFF, 15, 7, 38),
    LINDVER_SPEAR(Form.CRESCENT, 0xBAD6FF, 5, 1, 17),
    LINDVER_WING_PARRY(Form.FACETS, 0xBBDBFF, 4, 3, 16),
    LINDVER_DEATH_MARK(Form.SEAL, 0x9A66DF, 4, 7, 24);

    public enum Form { CRESCENT, LATTICE, STORM, GATES, FAULT, SEAL, CHAINS, SPIRAL, IMPLOSION, LANCE, FACETS, CLOCK, SKY_RIFT }

    private static final Map<String, ArenaResonanceProfile> NAMES = new HashMap<>();
    private static final ArenaResonanceProfile[] ALL = values();
    static {
        for (var profile : ALL) NAMES.put(profile.name(), profile);
    }

    public final Form form;
    public final int tint, count, recovery;
    public final double radius;

    ArenaResonanceProfile(Form form, int tint, double radius, int count, int recovery) {
        this.form = form;
        this.tint = tint;
        this.radius = radius;
        this.count = count;
        this.recovery = recovery;
    }

    public static ArenaResonanceProfile shenron(String skill) { return NAMES.get(skill); }

    public static ArenaResonanceProfile lindver(int skill) {
        return switch (skill) {
            case -1 -> LINDVER_SPEAR;
            case 1 -> LINDVER_POWER_BUFF;
            case 2 -> LINDVER_AIR_SLASH;
            case 3 -> LINDVER_DRAGON_VOLLEY;
            case 4 -> LINDVER_SHADOW_CHAIN;
            case 5 -> LINDVER_SWORD_STORM;
            case 6 -> LINDVER_FALLING_SWORD;
            case 7 -> LINDVER_DIVE_SLAM;
            case 8 -> LINDVER_CLAW_FRENZY;
            case 9 -> LINDVER_SHADOW_TRAP;
            case 10 -> LINDVER_HOMING_BARRAGE;
            case 11 -> LINDVER_IMPALE;
            case 12 -> LINDVER_AERIAL_ASSAULT;
            case 13 -> LINDVER_ENDER_DRAGON_SHADOW;
            case 14 -> LINDVER_ULTIMATE_LASER;
            default -> null;
        };
    }

    static ArenaResonanceProfile byId(int id) { return id < 0 || id >= ALL.length ? null : ALL[id]; }

    public static double intensity(int phase) {
        return switch (phase) { case 2 -> .65; case 3 -> .80; case 4 -> .93; case 5 -> 1.15; default -> .49; };
    }
}
