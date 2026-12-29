package com.bich.shenron.entity;

import net.minecraft.resources.ResourceLocation;

/** Weapon assets and visual scales for the held blade and both summoned forms. */
public final class LindverWeaponDefinition {
    public static final String ROOT_BONE = "Weapen";
    public static final String GRIP_BONE = "BladeLocator";
    public static final ResourceLocation MODEL = resource("geo/entity/lindver_weapon.geo.json");
    public static final ResourceLocation TEXTURE = resource("textures/entity/lindver.png");
    public static final ResourceLocation ANIMATIONS = resource("animations/entity/lindver_weapon.animation.json");
    // Exact transformed cube bound from tools/extract_lindver_weapon.cjs, in blocks from grip.
    public static final double NATIVE_TIP = 2.175351138967696D;
    public static final double NATIVE_HEEL = 1.784375011920929D;
    // Preserve the existing server's tip/contact trajectory and collider dimensions.
    // The renderer offsets the grip so the native tip follows this existing contact path.
    public static final double CONTACT_LENGTH = 6.7D;
    // All three forms are 20% larger, with the grip / leading-tip anchors retained.
    public static final float HELD_SCALE = 1.32F;
    public static final float STORM_SCALE = 0.60F;
    public static final float FALLING_VISUAL_MULTIPLIER = 2.10F;

    public static float chargeScale(float progress, float fullScale) {
        float ease = progress * progress * (3.0F - 2.0F * progress);
        return 0.14F + (fullScale - 0.14F) * ease;
    }

    public static double fallingGripOffset(float contactScale) {
        return (NATIVE_TIP * FALLING_VISUAL_MULTIPLIER - CONTACT_LENGTH) * contactScale;
    }

    public static double fallingCenterOffset(float contactScale) {
        return fallingGripOffset(contactScale)
                - (NATIVE_TIP - NATIVE_HEEL) * 0.5D * contactScale * FALLING_VISUAL_MULTIPLIER;
    }

    private LindverWeaponDefinition() { }
    private static ResourceLocation resource(String path) {
        return ResourceLocation.fromNamespaceAndPath("shenronvoid", path);
    }
}
