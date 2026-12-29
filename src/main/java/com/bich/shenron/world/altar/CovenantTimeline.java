package com.bich.shenron.world.altar;

import com.bich.shenron.combat.ShenronSwordRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared world-clock markers for the Shattered Covenant. */
public final class CovenantTimeline {
    public static final int CHANNEL = 60;
    public static final int SKY = 100, RIFT = 200, SWORD_IMPACT = 294;
    public static final int MUSIC = SKY;
    public static final int EMERGE = 320, LAND = 388, GRIP_ALIGN = 425, GRIP = 443;
    public static final int LOOK = 475, SILENCE = 490, RESTORE = 478, END = 500;
    public static final double PORTAL_HEIGHT = 23;
    public static final Vec3 PORTAL_CENTER = new Vec3(0, PORTAL_HEIGHT, 0);
    public static final double PORTAL_RADIUS = 7.5;
    public static final float PLANTED_SWORD_YAW = 24;
    public static final double CAGE_SCALE = 2.5;
    public static final double ARRIVAL_DISTANCE = 3.4;
    public static final double COLUMN_HEIGHT = PORTAL_HEIGHT;
    private static final double CAGE_REACH = 15 * CAGE_SCALE;
    // Includes the outer rune lightning and the full height of the column.
    public static final AABB CAGE_BOUNDS = new AABB(-CAGE_REACH, -1, -CAGE_REACH,
            CAGE_REACH, COLUMN_HEIGHT * CAGE_SCALE,
            CAGE_REACH).move(AltarEncounter.anchor());
    public static final int SWORD_DROP = 255;
    public static final double SWORD_EMBED = -.86;
    private static final Vec3 SWORD_NARROW_AXIS = Vec3.directionFromRotation(0, -PLANTED_SWORD_YAW);

    private CovenantTimeline() { }

    public static boolean visibleFrom(int layout, Vec3 point) {
        return CAGE_BOUNDS.distanceToSqr(point) <= 24 * 24 || ArenaBoundary.visibleFrom(layout, point, 112);
    }

    public static double envelope(double age, double start, double peak, double release, double end) {
        return ShenronSwordRules.between(age, start, peak) * (1 - ShenronSwordRules.between(age, release, end));
    }

    public static double descent(double age) {
        return PORTAL_HEIGHT * (1 - ShenronSwordRules.between(age, EMERGE + 4, LAND));
    }

    public static double swordScale(double age) {
        return 8 - 7.25 * ShenronSwordRules.between(age, SWORD_IMPACT + 8, GRIP_ALIGN);
    }

    public static double swordTipHeight(double age) {
        double fall = Math.clamp((age - SWORD_DROP) / (SWORD_IMPACT - SWORD_DROP), 0, 1);
        return PORTAL_HEIGHT + (SWORD_EMBED - PORTAL_HEIGHT) * fall * fall * fall;
    }

    /** Rendered point of the blade, including the short penetration after ground contact. */
    public static double swordContactHeight(double age) {
        double fall = Math.clamp((age - SWORD_DROP) / (SWORD_IMPACT - SWORD_DROP), 0, 1);
        double reveal = .82 * ShenronSwordRules.between(age, RIFT + 31, SWORD_DROP);
        return (PORTAL_HEIGHT - reveal) * (1 - fall * fall * fall)
                + SWORD_EMBED * ShenronSwordRules.between(age, SWORD_IMPACT, SWORD_IMPACT + 4);
    }

    /** A new observer starts at the current phase and never replays a missed burst. */
    public static boolean crossedVisualCue(double previous, double age, int cue) {
        return previous < cue && age >= cue && age - cue < 5;
    }

    public static double gripWeight(double age) {
        return ShenronSwordRules.between(age, GRIP_ALIGN, GRIP);
    }

    public static Vec3 arrivalOffset(double age, float yaw) {
        Vec3 approach = Vec3.directionFromRotation(0, yaw).scale(-1);
        if (age < LAND) {
            // Start on the thin side of the embedded blade, then join the authored landing mark.
            Vec3 entry = SWORD_NARROW_AXIS.scale(approach.dot(SWORD_NARROW_AXIS) < 0 ? -1 : 1);
            var offset = entry.lerp(approach, ShenronSwordRules.between(age, EMERGE + 18, LAND));
            return offset.scale(ARRIVAL_DISTANCE).add(0, descent(age), 0);
        }
        double distance = ARRIVAL_DISTANCE - 2.48 * ShenronSwordRules.between(age, LAND + 3, GRIP_ALIGN + 5)
                - .92 * ShenronSwordRules.between(age, GRIP + 8, LOOK - 1);
        return approach.scale(distance);
    }

    public static double materialization(double age) {
        return ShenronSwordRules.between(age, EMERGE, EMERGE + 46);
    }

    public static double landingPose(double age) {
        return envelope(age, LAND - 7, LAND + 4, LAND + 8, GRIP_ALIGN - 6);
    }
}
