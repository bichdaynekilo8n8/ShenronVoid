package com.bich.shenron.combat;

import net.minecraft.util.Mth;

/** Server-side shield rules shared by combat and UI logic. */
public final class ShenronShieldSystem {
    public static final float MAX_SHIELD = 3000.0F;
    public static final float DAMAGE_CAP_PERCENT = 0.10F;
    public static final float PHASE_FIVE_DAMAGE_CAP_PERCENT = ShenronPhase5Rules.SHIELD_HIT_CAP;
    public static final int DAMAGE_INTERVAL_TICKS = 8;
    public static final int REGEN_DELAY_TICKS = 20 * 12;

    private ShenronShieldSystem() {}

    public static float clampShield(float value) {
        return clampShield(value, MAX_SHIELD);
    }

    public static float clampShield(float value, float maximum) {
        return Float.isFinite(value) && Float.isFinite(maximum) && maximum > 0.0F
                ? Mth.clamp(value, 0.0F, maximum) : 0.0F;
    }

    public static float calculateShieldDamage(float incomingDamage) {
        return calculateShieldDamage(incomingDamage, MAX_SHIELD);
    }

    public static float calculateShieldDamage(float incomingDamage, float maximum) {
        return calculateShieldDamage(incomingDamage, maximum, DAMAGE_CAP_PERCENT);
    }

    public static float calculateShieldDamage(float incomingDamage, float maximum, float capPercent) {
        return calculateShieldDamage(incomingDamage, maximum, capPercent, false);
    }

    public static float calculateShieldDamage(float incomingDamage, float maximum, float capPercent, boolean stunned) {
        if (!Float.isFinite(incomingDamage) || incomingDamage <= 0.0F
                || !Float.isFinite(maximum) || maximum <= 0.0F
                || !Float.isFinite(capPercent) || capPercent <= 0.0F) {
            return 0.0F;
        }
        // Scaling the lesser value scales damage and cap exactly once.
        float capped = Math.min(incomingDamage, maximum * Math.min(DAMAGE_CAP_PERCENT, capPercent));
        return ShenronRestorationRules.amplify(capped, stunned);
    }

    public static float getShieldRatio(float shield) {
        return getShieldRatio(shield, MAX_SHIELD);
    }

    public static float getShieldRatio(float shield, float maximum) {
        return maximum > 0.0F ? clampShield(shield, maximum) / maximum : 0.0F;
    }

    public static boolean isShieldBroken(float shield) {
        return shield <= 0.0F;
    }
}
