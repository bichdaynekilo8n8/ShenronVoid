package com.bich.shenron.combat;

/** Independent durability; magic's break threshold applies to ONE hit, never an accumulated total. */
public final class ShenronOrbitalShieldRules {
    public static final int COUNT = 5;
    public static final float MAX_DURABILITY = 2000.0F;
    public static final float MAGIC_BREAK_DAMAGE = 20.0F;
    public static final int ORBIT_TICKS = 160;
    private ShenronOrbitalShieldRules() { }

    public static float clamp(float value) {
        return Float.isFinite(value) ? Math.max(0.0F, Math.min(MAX_DURABILITY, value)) : 0.0F;
    }
    public static float durabilityAfter(float health, float damage, boolean magic) {
        health = clamp(health);
        if (!Float.isFinite(damage) || damage <= 0.0F) return health;
        return magic ? (damage >= MAGIC_BREAK_DAMAGE ? 0.0F : health)
                : Math.max(0.0F, health - damage);
    }
    public static float overflow(float health, float damage, boolean magic) {
        health = clamp(health);
        if (!Float.isFinite(damage) || damage <= 0.0F || health <= 0.0F) return damage;
        return magic ? 0.0F : Math.max(0.0F, damage - clamp(health));
    }
    public static double angle(double tick, int slot) {
        return (tick % ORBIT_TICKS) * Math.PI * 2.0D / ORBIT_TICKS
                + slot * Math.PI * 2.0D / COUNT;
    }
}
