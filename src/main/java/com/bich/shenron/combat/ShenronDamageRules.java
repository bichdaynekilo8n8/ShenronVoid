package com.bich.shenron.combat;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import java.util.Locale;

/**
 * Day 16: quy tac sat thuong bat bien cua Shenron.
 * Mien nhiem Void va sat thuong xuyen giap, khong chan damage thuong cua mod.
 */
public final class ShenronDamageRules {
    public static final int HP_LOCK_TICKS = 20;
    public static final float MAX_DAMAGE_PER_HIT = 100.0F;
    // Noi tai 1 (Phase 1 va Phase 2): mat 1% HP => +0.9% mien thuong.
    private static final double DAMAGE_REDUCTION_PER_LOST_HEALTH = 0.90D;

    public static final TagKey<DamageType> IMMUNE_DAMAGE = TagKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "shenron_immune")
    );
    public static final TagKey<DamageType> ALLOWED_CUSTOM_DAMAGE = TagKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(
                    "shenronvoid", "shenron_allowed_custom_damage")
    );

    private ShenronDamageRules() {
    }

    public static boolean isImmuneDamage(DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(DamageTypes.GENERIC_KILL)) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)
                || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypes.THORNS)
                || source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypes.FALL)
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.FLY_INTO_WALL)
                || source.is(DamageTypes.DROWN)
                || source.is(DamageTypes.FREEZE)
                || source.is(DamageTypes.LIGHTNING_BOLT)
                || source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || source.is(IMMUNE_DAMAGE)) {
            return true;
        }
        if (source.getEntity() == null && source.getDirectEntity() == null) return true;

        // Khong override tag bypasses_armor/immune qua whitelist.
        if (source.is(ALLOWED_CUSTOM_DAMAGE)) return false;

        ResourceLocation registryLocation = source.typeHolder().unwrapKey()
                .map(key -> key.location())
                .orElse(null);
        // Chi xem path, khong suy doan qua namespace hay ten message.
        return registryLocation != null
                && hasProtectedDamagePath(registryLocation.getPath());
    }

    public static boolean isSelfInflicted(DamageSource source, Entity shenron) {
        if (source == null || shenron == null) return false;
        Entity attacker = source.getEntity();
        Entity projectile = source.getDirectEntity();
        return isProtectedAlly(shenron, attacker) || isProtectedAlly(shenron, projectile);
    }

    private static boolean isProtectedAlly(Entity boss, Entity other) {
        return other != null && (other == boss || boss.isAlliedTo(other) || other.isAlliedTo(boss));
    }

    private static boolean hasProtectedDamagePath(String rawName) {
        if (rawName == null || rawName.isBlank()) return false;
        String name = rawName.toLowerCase(Locale.ROOT)
                .replace('/', '_')
                .replace('.', '_')
                .replace('-', '_');
        return name.equals("void") || name.startsWith("void_")
                || name.endsWith("_void")
                || name.equals("reflect") || name.startsWith("reflect_")
                || name.equals("reflected_damage")
                || name.equals("retaliation") || name.equals("returned_damage")
                || name.equals("true_damage") || name.equals("truedamage")
                || name.equals("absolute_damage") || name.equals("pure_damage")
                || name.equals("armor_piercing") || name.equals("armorpiercing")
                || name.equals("bypass_armor") || name.equals("bypasses_armor")
                || name.equals("out_of_world") || name.equals("out_of_bounds");
    }

    /** Same hit budget for the outer integrity floor and final Pre calculation.
     * The floor only bounds a write. It never feeds scaled damage into another stage. */
    public static float healthBudget(float damage, boolean stunned) {
        return ShenronRestorationRules.amplify(capIncomingDamage(damage), stunned);
    }

    /** Gioi han sat thuong bat ke damage type (tru lenh quan tri /kill). */
    public static float capIncomingDamage(float damage) {
        if (!Float.isFinite(damage) || damage <= 0.0F) {
            return 0.0F;
        }
        return Math.min(damage, MAX_DAMAGE_PER_HIT);
    }

    /**
     * Ty le mien thuong tinh tu HP dang thieu, KHONG tinh Shield.
     * 100% HP: 0%; 50% HP: 45%; 10% HP: 81%; toi da 90%.
     */
    public static float getPassiveOneDamageReduction(float currentHealth, float maximumHealth) {
        if (!Float.isFinite(currentHealth) || !Float.isFinite(maximumHealth)
                || maximumHealth <= 0.0F) {
            return 0.0F;
        }
        double missingHealthRatio = Math.max(0.0D, Math.min(
                1.0D, 1.0D - (double) currentHealth / maximumHealth
        ));
        return (float) (missingHealthRatio * DAMAGE_REDUCTION_PER_LOST_HEALTH);
    }

    /** Chi giam damage di vao HP; tuyet doi khong goi khi tru Shield. */
    public static float applyPassiveOneToHealth(
            float damage, float currentHealth, float maximumHealth
    ) {
        if (!Float.isFinite(damage) || damage <= 0.0F) {
            return 0.0F;
        }
        return damage * (1.0F - getPassiveOneDamageReduction(currentHealth, maximumHealth));
    }

}
