package com.bich.shenron.combat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Presentation-only snapshot on the tracked boss entity. Skill IDs are stable across goal reordering. */
public record ShenronCombatCue(int skill, long cast, long started, long changed, Stage stage, int duration,
                               int phase, boolean rage, Vec3 focus) {
    public enum Stage { PREPARATION, RELEASE, IMPACT, AFTERMATH, CLEANUP }

    public static final int HEAVENLY_PUNISHMENT = 37;
    private static final String[] EARLY = {"VOID_SLASH", "ABYSS_STRIKE", "VOID_PULSE", "PHASE1_HEAL",
            "VOID_TELEPORT", "ABYSS_NOVA", "VOID_GRASP", "DARK_METEOR", "COUNTER_BURST"};
    private static final String[] NATIVE = {
            "INHERITED_SLASH", "INHERITED_HEAL", "SKY_LASERS", "SHADOW_CLONES",
            "GIANT_SWORD", "AREA_CURSE", "THROAT_GRAB", "PHASE3_CLONES",
            "TORNADO_FIELD", "BLACK_HOLE", "AIR_SLASH_BARRAGE", "GIANT_ARROW",
            "RADIAL_SLASH", "REFLECT_SHIELD", "PHASE3_BEAM", "ABSORPTION_PUNISH",
            "VOID_ORB", "INJURY_PUNCH", "LINDVER_SHADOW", "GIANT_SHADOW",
            "LINDVER_SHADOW_ULTIMATE", "ABSOLUTE_ANNIHILATION", "TEMPORAL_DOMINION", "THUNDERSTORM",
            "PHASE5_MIRROR", "METEOR_SHOWER", "SHIELD_RESTORATION", "RANDOM_TELEPORT",
            "ORBITAL_SHIELDS", "TEMPORAL_DOMAIN", "WARDEN_SUMMON", "ABYSS_SCYTHE",
            "CELESTIAL_ANNIHILATION", "ABSOLUTE_COMMAND", "ABYSS_VORTEX", "REALITY_INVERSION",
            "HEAVENLY_PUNISHMENT"
    };

    public static int id(String name) {
        for (int i = 0; i < EARLY.length; i++) if (EARLY[i].equals(name)) return 101 + i;
        for (int i = 0; i < NATIVE.length; i++) if (NATIVE[i].equals(name)) return i + 1;
        return 0;
    }

    public String name() { return name(skill); }

    public static String name(int skill) {
        if (skill >= 101 && skill < 101 + EARLY.length) return EARLY[skill - 101].toLowerCase(Locale.ROOT);
        return skill > 0 && skill <= NATIVE.length ? NATIVE[skill - 1].toLowerCase(Locale.ROOT) : "";
    }

    public boolean matches(String name) {
        if (skill == id(name)) return true;
        return skill == 102 && name.equals("INHERITED_SLASH")
                || skill == 103 && name.equals("PHASE_ONE_ORBS")
                || skill == 104 && name.equals("INHERITED_HEAL");
    }

    public ShenronCombatCue advance(Stage next, long now, Vec3 point) {
        if (stage == Stage.CLEANUP || next.ordinal() < stage.ordinal()) return this;
        if (point == null || !Double.isFinite(point.lengthSqr())) point = focus;
        if (stage == next && (next != Stage.IMPACT || changed + 2 > now || focus.distanceToSqr(point) < .0625))
            return this;
        return new ShenronCombatCue(skill, cast, started, now, next, duration, phase, rage, point);
    }

    public CompoundTag write() {
        var tag = new CompoundTag();
        tag.putInt("Skill", skill);
        tag.putLong("Cast", cast);
        tag.putLong("Start", started);
        tag.putLong("Changed", changed);
        tag.putInt("Stage", stage.ordinal());
        tag.putInt("Duration", duration);
        tag.putInt("Phase", phase);
        tag.putBoolean("Rage", rage);
        tag.putDouble("X", focus.x);
        tag.putDouble("Y", focus.y);
        tag.putDouble("Z", focus.z);
        return tag;
    }

    public static ShenronCombatCue read(CompoundTag tag) {
        int skill = tag.getInt("Skill"), step = tag.getInt("Stage"), duration = tag.getInt("Duration");
        if (name(skill).isEmpty() || step < 0 || step >= Stage.values().length || duration < 1 || duration > 4800)
            return null;
        var point = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        long started = tag.getLong("Start"), changed = tag.getLong("Changed");
        if (started > changed || !Double.isFinite(point.lengthSqr())) return null;
        return new ShenronCombatCue(skill, tag.getLong("Cast"), started, changed, Stage.values()[step],
                duration, tag.getInt("Phase"), tag.getBoolean("Rage"), point);
    }
}
