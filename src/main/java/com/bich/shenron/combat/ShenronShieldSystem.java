package com.bich.shenron.combat;

import net.minecraft.util.Mth;

/** Server-side shield rules shared by combat and UI logic. */
public final class ShenronShieldSystem {
    public static final float MAX_SHIELD = 1000.0F;
    public static final float DAMAGE_CAP_PERCENT = 0.12F;
    public static final int REGEN_DELAY_TICKS = 20 * 10;

    private ShenronShieldSystem() {}

    public static float clampShield(float value) {
        return Float.isFinite(value) ? Mth.clamp(value, 0.0F, MAX_SHIELD) : 0.0F;
    }

    public static float calculateShieldDamage(float incomingDamage) {
        if (!Float.isFinite(incomingDamage) || incomingDamage <= 0.0F) {
            return 0.0F;
        }
        return Math.min(incomingDamage, MAX_SHIELD * DAMAGE_CAP_PERCENT);
    }

    public static float getShieldRatio(float shield) {
        return clampShield(shield) / MAX_SHIELD;
    }

    public static boolean isShieldBroken(float shield) {
        return shield <= 0.0F;
    }
}
