package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/** Damage authority. Mixed Phase-1 attacks deliberately use one physical and one magic hit. */
public final class ShenronCombatDamage {
    private static final ThreadLocal<DamageSource> EXACT_BUDGET = new ThreadLocal<>();

    /** A reflected/remembered budget already includes its input's strength scaling.
     * Only prevents applying the caster's Rage multiplier a second time; ordinary defenses and mod hooks remain.
     */
    public static <T> T exactBudget(DamageSource source, java.util.function.Supplier<T> damage) {
        DamageSource previous=EXACT_BUDGET.get();EXACT_BUDGET.set(source);
        try { return damage.get(); }
        finally { if(previous==null)EXACT_BUDGET.remove();else EXACT_BUDGET.set(previous); }
    }
    public static boolean exactBudgetActive(DamageSource source) { return EXACT_BUDGET.get()==source; }

    public enum Kind {
        PHYSICAL,
        VOID_MAGIC
    }

    private ShenronCombatDamage() {}

    /** One Void Strike contact. Both native damage sources use the same maximum-HP snapshot. */
    public static boolean hitVoidStrike(ShenronBossEntity boss, LivingEntity victim) {
        if (!canUsePhaseOneDamage(boss, victim) || !boss.isValidCombatTarget(victim)) return false;
        float component = (float) (5.0D + 0.02D * victim.getMaxHealth());
        if (!Float.isFinite(component) || component <= 0) return false;
        double before = (double) victim.getHealth() + victim.getAbsorptionAmount();
        boolean hit = applyExactComponent(victim, boss.damageSources().mobAttack(boss), component);
        if (canUsePhaseOneDamage(boss, victim) && boss.isValidCombatTarget(victim))
            hit = applyExactComponent(victim, boss.damageSources().source(DamageTypes.MAGIC, boss), component) || hit;
        boolean landed = hit && (victim.getHealth() + (double) victim.getAbsorptionAmount() < before
                || com.bich.shenron.command.CommandImmortality.enabled(victim));
        if (landed && boss.usesPhase5Tactics())
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss, "INHERITED_SLASH", victim);
        return landed;
    }

    public static boolean hitVoidBullet(ShenronBossEntity boss, LivingEntity victim) {
        if (!canUsePhaseOneDamage(boss, victim) || !boss.isValidCombatTarget(victim)) return false;
        float damage = (float) (4.0D + 0.02D * victim.getMaxHealth());
        return Float.isFinite(damage) && damage > 0
                && applyExactComponent(victim, boss.damageSources().source(DamageTypes.MAGIC, boss), damage);
    }

    static boolean applyExactComponent(LivingEntity victim, DamageSource source, float damage) {
        int previous = victim.invulnerableTime;
        victim.invulnerableTime = 0;
        try {
            return exactBudget(source, () -> victim.hurt(source, damage));
        } finally {
            victim.invulnerableTime = Math.max(previous, victim.invulnerableTime);
        }
    }
    /** Compatibility entry point for percentage-only damage. */
    public static boolean hitPhase1Percentages(ShenronBossEntity boss, LivingEntity victim,
                                               double physicalRatio, double magicRatio) {
        return hitPhase1Mixed(boss, victim, 0.0D, physicalRatio, 0.0D, magicRatio);
    }

    /** Apply physical and magic components as two real damage types. */
    public static boolean hitPhase1Mixed(
            ShenronBossEntity boss, LivingEntity victim,
            double physicalFlat, double physicalRatio,
            double magicFlat, double magicRatio
    ) {
        if (!canUsePhaseOneDamage(boss, victim)
                || physicalFlat < 0.0D || physicalRatio < 0.0D
                || magicFlat < 0.0D || magicRatio < 0.0D) return false;

        double maxHp = Math.max(0.0D, victim.getMaxHealth());
        double growth = boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        double physical = (physicalFlat + maxHp * physicalRatio) * growth;
        double magic = (magicFlat + maxHp * magicRatio) * growth;
        boolean hit = false;

        if (Double.isFinite(physical) && physical > 0.0D) {
            victim.invulnerableTime = 0;
            hit = victim.hurt(boss.damageSources().mobAttack(boss),
                    (float) Math.min(physical, Float.MAX_VALUE));
        }
        if (canUsePhaseOneDamage(boss, victim) && Double.isFinite(magic) && magic > 0.0D) {
            victim.invulnerableTime = 0;
            hit = victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                    (float) Math.min(magic, Float.MAX_VALUE)) || hit;
        }
        if(hit&&boss.usesPhase5Tactics())com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss,"INHERITED_SLASH",victim);
        return hit;
    }

    /** Phase-1 magic formula: flat + target max-health percentage. */
    public static boolean hitPhase1Magic(
            ShenronBossEntity boss, LivingEntity victim,
            double flatDamage, double maxHealthRatio
    ) {
        if (!canUsePhaseOneDamage(boss, victim)
                || flatDamage < 0.0D || maxHealthRatio < 0.0D) return false;
        double raw = (flatDamage + Math.max(0.0D, victim.getMaxHealth()) * maxHealthRatio)
                * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        if (!Double.isFinite(raw) || raw <= 0.0D) return false;
        victim.invulnerableTime = 0;
        return victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                (float) Math.min(raw, Float.MAX_VALUE));
    }

    private static boolean canUsePhaseOneDamage(
            ShenronBossEntity boss, LivingEntity victim
    ) {
        if (!(boss.level() instanceof ServerLevel) || !boss.isAlive() || boss.isCombatSuppressed()
                || (!boss.isPhase1() && !boss.isPhase2())
                || victim == null || !victim.isAlive() || victim == boss
                || boss.isAlliedTo(victim) || victim.isAlliedTo(boss)) {
            return false;
        }
        if (victim instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return true;
    }

    public static boolean hit(ShenronBossEntity boss, LivingEntity victim,
                              Kind kind, float skillMultiplier) {
        if (!(boss.level() instanceof ServerLevel)
                || !boss.isAlive() || boss.isCombatSuppressed() || boss.isAwakening()
                || victim == null || !victim.isAlive() || victim == boss
                || !Float.isFinite(skillMultiplier) || skillMultiplier <= 0.0F) {
            return false;
        }
        if (victim instanceof Player player
                && (player.isCreative() || player.isSpectator())) {
            return false;
        }

        boolean phase2 = boss.isPhase2();
        boolean magic = kind == Kind.VOID_MAGIC;

        // Stronger skills, but still bounded for ordinary (non-ultimate) hits.
        double percent = phase2
                ? (magic ? 0.075D : 0.045D)
                : (magic ? 0.050D : 0.030D);
        double bonusCap = phase2
                ? (magic ? 18.0D : 12.0D)
                : (magic ? 9.0D : 6.0D);
        double totalCap = phase2 ? 54.0D : 36.0D;

        double attack = Math.max(0.0D, com.bich.shenron.combat.RealityInversion.raw(() -> boss.getAttributeValue(Attributes.ATTACK_DAMAGE)));
        double base = attack * (phase2 ? 1.55D : 1.15D)
                * (magic ? 1.05D : 1.0D) * skillMultiplier;
        // The clone's ATTACK_DAMAGE is already scaled; scale only the
        // percent-based bonus and cap to avoid applying the factor twice.
        double shadowScale = boss.getAttackOutputScale();
        double hpBonus = Math.min(Math.max(0.0D, victim.getMaxHealth()) * percent, bonusCap)
                * shadowScale;
        // Ap dung tang truong SAU cap sat thuong ky nang: cap cu van can bang
        // damage ban dau, nhung khong khoa kha nang lon manh theo thoi gian.
        double total = Math.min(base + hpBonus, totalCap * shadowScale)
                * boss.getAttackGrowthMultiplier();
        if (!Double.isFinite(total) || total <= 0.0D) {
            return false;
        }

        if (boss.isAlliedTo(victim) || victim.isAlliedTo(boss)) return false;
        // Vanilla MAGIC type, van co Entity gay ra damage de quy trach nhiem.
        DamageSource source = magic
                ? boss.damageSources().source(DamageTypes.MAGIC, boss)
                : boss.damageSources().mobAttack(boss);
        return victim.hurt(source, (float) Math.min(total, Float.MAX_VALUE));
    }

    /** Phase-5 skill 18: one ordinary physical damage event, preserving armor and damage hooks. */
    public static boolean hitInjuryPunch(ShenronBossEntity boss, LivingEntity victim) {
        if (!boss.canUseFullPhase5Skills() || !canHit(boss, victim)) return false;
        double raw = ShenronInjuryRules.baseDamage(victim.getMaxHealth())
                * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        if (!Double.isFinite(raw) || raw <= 0) return false;
        victim.invulnerableTime = 0;
        return victim.hurt(boss.damageSources().mobAttack(boss), (float)Math.min(Float.MAX_VALUE, raw));
    }

    /** Phase-2 sky laser: 10 + 8% target maximum health, as magic damage. */
    public static boolean hitLaser(ShenronBossEntity boss, LivingEntity victim) {
        if (!canHit(boss, victim)) return false;
        double raw = (10.0D + victim.getMaxHealth() * 0.08D)
                * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        if (!Double.isFinite(raw) || raw <= 0.0D) return false;
        double before = (double) victim.getHealth() + victim.getAbsorptionAmount();
        victim.invulnerableTime = 0;
        boolean registered = victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                (float) Math.min(Float.MAX_VALUE, raw));
        boolean landed = registered && (com.bich.shenron.command.CommandImmortality.enabled(victim)
                || (double) victim.getHealth() + victim.getAbsorptionAmount() < before);
        if (landed) com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedTacticalHit(boss, "SKY_LASERS", victim);
        return landed;
    }

    /** Skill 26: fixed 240 physical + 120 magic; no capped or percentage-damage helper. */
    public static boolean hitMeteorShower(ShenronBossEntity boss, LivingEntity victim) {
        if (!(boss.level() instanceof ServerLevel) || !boss.canUsePhase5Offense()
                || !boss.isAlive() || boss.isCombatSuppressed() || boss.isAwakening() || !boss.isValidCombatTarget(victim)
                || victim.isAlliedTo(boss)) return false;
        double before = (double) victim.getHealth() + victim.getAbsorptionAmount();
        victim.invulnerableTime = 0;
        double scale=boss.getAttackGrowthMultiplier()*boss.getAttackOutputScale();
        boolean hit = victim.hurt(boss.damageSources().mobAttack(boss), (float)Math.min(Float.MAX_VALUE,240.0F*scale));
        if (canHit(boss, victim)) {
            victim.invulnerableTime = 0;
            hit = victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss), (float)Math.min(Float.MAX_VALUE,120.0F*scale)) || hit;
        }
        return hit && (com.bich.shenron.command.CommandImmortality.enabled(victim)
                || (double) victim.getHealth() + victim.getAbsorptionAmount() < before);
    }

    /** Phase-5 skill 24: exactly 2 + 2% target maximum HP, magic per strike. */
    public static boolean hitThunderstorm(ShenronBossEntity boss, LivingEntity victim) {
        if (!boss.canUsePhase5Offense() || !canHit(boss, victim)) return false;
        double raw = (2.0D + victim.getMaxHealth() * 0.02D)
                * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        if (!Double.isFinite(raw) || raw <= 0.0D) return false;
        // Every one of the ten strikes must be able to register independently.
        victim.invulnerableTime = 0;
        return victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                (float) Math.min(Float.MAX_VALUE, raw));
    }

    /**
     * Kiem khong lo (10 giay):
     * Total = [1000 + 100% max HP muc tieu + 100% max HP Shenron]
     *         x tang truong x he so ban sao.
     * Each of the three damage types receives the FULL formula.
     */
    public static boolean hitUncappedSword(ShenronBossEntity boss, LivingEntity victim) {
        return hitUncappedSword(boss, victim, 1.0D);
    }

    /** Skill 20 keeps all three native damage types and multiplies each exactly once. */
    public static boolean hitUncappedSword(ShenronBossEntity boss, LivingEntity victim,
                                           double damageMultiplier) {
        if (!canHit(boss, victim) || !Double.isFinite(damageMultiplier)
                || damageMultiplier <= 0.0D) return false;
        return ShenronSwordDamage.apply(boss, victim, damageMultiplier);
    }

    /** Phase 3 grab: magic damage every 0.5s; only actual lost HP is stolen. */
    public static float hitPhase3Drain(ShenronBossEntity boss, LivingEntity victim) {
        if (!boss.hasAdvancedCombatSkills() || !canHit(boss, victim)) return 0.0F;
        double raw = (10.0D + victim.getMaxHealth() * 0.01D)
                * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        if (!Double.isFinite(raw) || raw <= 0.0D) return 0.0F;
        float healthBefore = victim.getHealth();
        victim.invulnerableTime = 0;
        victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                (float) Math.min(Float.MAX_VALUE, raw));
        return Math.max(0.0F, healthBefore - victim.getHealth());
    }

    /** Phase 3 throw: damage is applied once, on a real world obstacle collision. */
    public static boolean hitPhase3ThrowCollision(ShenronBossEntity boss, LivingEntity victim) {
        if (!boss.hasAdvancedCombatSkills() || !canHit(boss, victim)) return false;
        double raw = (20.0D + victim.getHealth() * 0.10D)
                * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
        if (!Double.isFinite(raw) || raw <= 0.0D) return false;
        victim.invulnerableTime = 0;
        return victim.hurt(boss.damageSources().mobAttack(boss),
                (float) Math.min(Float.MAX_VALUE, raw));
    }

    private static boolean canHit(ShenronBossEntity boss, LivingEntity victim) {
        return boss.level() instanceof ServerLevel && boss.isAlive() && !boss.isRemoved()
                && !boss.isCombatSuppressed() && boss.isPhase2()
                && victim != null && victim.isAlive() && victim != boss
                && com.bich.shenron.world.altar.AltarEncounter.affects(boss, victim)
                && !boss.isAlliedTo(victim) && !victim.isAlliedTo(boss)
                && !(victim instanceof Player player && (player.isCreative() || player.isSpectator()));
    }
}
