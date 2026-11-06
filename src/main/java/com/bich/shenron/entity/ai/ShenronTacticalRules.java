package com.bich.shenron.entity.ai;

/** Pure tactical policy. Existing weights, damage, animations and cooldowns remain authoritative. */
public final class ShenronTacticalRules {
    private ShenronTacticalRules() { }
    // Shenron's internal phase IDs are 0 (Phase 1), 2, 3, 4, 5; ID 1 is Awakening.
    public static boolean enabled(int phase) { return phase == 0 || phase == 2 || phase == 3; }
    public record Situation(double distance, double horizontal, double height, boolean sight,
                            double health, double shield, boolean blocking, boolean moving,
                            boolean airborne, ShenronCombatMemory.Profile learned) { }

    /** Additional spatial gates, applied after the existing phase/resource/cooldown gates. */
    public static boolean suitable(String skill, Situation s) {
        if (!Double.isFinite(s.distance) || !Double.isFinite(s.height)) return false;
        return switch (skill) {
            case "INHERITED_SLASH" -> s.sight && s.distance <= 28;
            case "SKY_LASERS", "SHADOW_CLONES" -> s.distance <= 32;
            case "AIR_SLASH_BARRAGE" -> s.sight && s.distance <= 42;
            case "GIANT_ARROW" -> s.sight && s.distance <= 48;
            case "PHASE3_BEAM" -> s.sight && s.distance <= 36;
            case "VOID_ORB" -> s.sight && s.distance <= 28;
            case "COUNTER_BURST" -> s.horizontal <= 6.5 && s.height >= -2.5 && s.height <= 3.5;
            case "DARK_METEOR" -> s.distance <= 32;
            case "VOID_TELEPORT" -> s.distance <= 24;
            case "AREA_CURSE" -> s.horizontal <= 15 && Math.abs(s.height) <= 15;
            case "ABYSS_NOVA" -> s.sight && s.horizontal <= 5.8 && s.height >= -2.5 && s.height <= 3.5;
            case "VOID_GRASP" -> s.sight && s.distance >= 3 && s.distance <= 12
                    && s.horizontal <= 7 && Math.abs(s.height) <= 3.5;
            case "THROAT_GRAB" -> s.sight && s.distance <= 28;
            case "GIANT_SWORD" -> s.sight && s.distance <= 24;
            case "TORNADO_FIELD" -> s.horizontal <= 21.5 && Math.abs(s.height) <= 12;
            case "RADIAL_SLASH" -> Math.abs(s.height) <= 4 && s.sight;
            case "BLACK_HOLE" -> s.sight && s.distance <= 36;
            default -> true;
        };
    }
    /** Multipliers act on the existing context-adjusted score, never replace the designer's points. */
    public static double utility(String skill, Situation s) {
        var m = s.learned;
        boolean dodging = m.dodges() >= 2;
        boolean blocking = s.blocking || m.blocking() >= 0.35;
        boolean flying = s.airborne || m.airborne() >= 0.55;
        boolean ranged = m.ranged() >= 0.35;
        double factor = switch (skill) {
            case "INHERITED_HEAL" -> s.health < 0.40 ? 1.8 : s.health < 0.65 ? 1.3 : 1;
            case "AREA_CURSE", "VOID_GRASP", "BLACK_HOLE" -> dodging || blocking ? 1.75 : 1;
            case "SKY_LASERS", "DARK_METEOR" -> flying || dodging ? 1.6 : 1;
            case "GIANT_SWORD", "GIANT_ARROW" -> dodging || s.moving ? 0.55 : 1.2;
            case "REFLECT_SHIELD" -> ranged ? 1.8 : 0.65;
            case "VOID_TELEPORT" -> !s.sight || ranged || s.distance > 12 ? 1.7 : 1;
            case "THROAT_GRAB" -> blocking || dodging ? 1.5 : 1;
            case "ABYSS_NOVA", "RADIAL_SLASH" -> s.horizontal <= 4 ? 1.5 : 1;
            case "AIR_SLASH_BARRAGE", "PHASE3_BEAM", "INHERITED_SLASH" -> flying || ranged ? 1.25 : 1;
            case "SHADOW_CLONES", "PHASE3_CLONES" -> s.shield < 0.3 || s.health < 0.5 ? 1.45 : 1;
            default -> 1;
        };
        if (s.shield < 0.3 && (skill.equals("GIANT_SWORD") || skill.equals("GIANT_ARROW"))) factor *= 0.6;
        return factor;
    }
    public static boolean canChain(int phase, int castPhase, boolean sameTarget, boolean ready,
                                   boolean stateValid, boolean interrupted, boolean landed,
                                   boolean suitable, long now, long expires) {
        return enabled(phase) && phase == castPhase && sameTarget && ready && stateValid
                && !interrupted && landed && suitable && now <= expires;
    }
    public static double desiredGroundRange(int phase, double shield, ShenronCombatMemory.Profile m) {
        if (m.ranged() >= 0.35) return phase == 0 ? 2.8 : 3.5;
        return phase == 0 ? 3.35 : shield < 0.3 ? 6.5 : 5.25;
    }
}
