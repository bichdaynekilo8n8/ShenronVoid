package com.bich.shenron.entity.ai;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.combat.ShenronCombatDamage;
import com.bich.shenron.combat.ShenronStunHandler;
import com.bich.shenron.combat.SkillMomentPacket;
import com.bich.shenron.entity.ShenronBossEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;


import java.util.EnumSet;

/**
 * Ngay 24 - Framework Ultimate rieng cho Void Annihilation.
 * Toan bo state, warning, impact va damage chay tren server.
 */
public final class ShenronUltimateGoal extends Goal {

    public static final int CAST_DURATION_TICKS = 100;

    public static final int IMPACT_TICK = 72;
    private static final int WARNING_INTERVAL = 6;
    private static final double NORMAL_RADIUS = 8.5D;
    private static final double RAGE_RADIUS = 9.5D;

    private final ShenronBossEntity boss;

    private LivingEntity target;
    private Vec3 impactCenter;
    private int elapsedTicks;
    private boolean impactResolved;
    private int observedCombatPhase = -1;
    private int earliestUltimateTick;
    private int castPhase = -1;
    private static final int PHASE_OPENING_DELAY_TICKS = 160;

    public ShenronUltimateGoal(ShenronBossEntity boss) {
        this.boss = boss;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (boss.isPhase5()) return false;
        int phase = boss.getCombatPhase();
        if (phase != observedCombatPhase) {
            observedCombatPhase = phase;
            earliestUltimateTick = boss.tickCount + PHASE_OPENING_DELAY_TICKS;
        }
        // The awakening sequence may last much longer than the initial delay.
        // Always leave a real Phase 2/3 opening for ordinary inherited skills.
        if (boss.isAwakening()) {
            earliestUltimateTick = boss.tickCount + PHASE_OPENING_DELAY_TICKS;
            return false;
        }
        if (boss.tickCount < earliestUltimateTick
                || boss.hasCounterattackRequest()) {
            return false;
        }
        if (!boss.canStartVoidUltimate() || ShenronStunHandler.isStunned(boss)) {
            return false;
        }

        LivingEntity currentTarget = boss.getTarget();
        if (!boss.isValidCombatTarget(currentTarget)
                || boss.distanceTo(currentTarget) > 24.0D
                || (ShenronTacticalRules.enabled(phase)
                    && (!boss.hasLineOfSight(currentTarget) || boss.hasTacticalSlashRequest()))) {
            return false;
        }

        // The ultimate is an opportunity, not an automatic first move whenever
        // its cooldown reaches zero. At critical HP, favor a decisive cast.
        float healthRatio = boss.getHealth() / Math.max(1.0F, boss.getMaxHealth());
        float castChance = healthRatio <= 0.35F ? 0.18F : 0.065F;
        if (boss.getRandom().nextFloat() >= castChance) {
            return false;
        }

        target = currentTarget;
        return true;
    }

    @Override
    public void start() {
        if (!boss.canStartVoidUltimate() || !boss.isValidCombatTarget(target)
                || boss.getTarget() != target || boss.getCombatPhase() != observedCombatPhase
                || ShenronStunHandler.isStunned(boss)) return;
        castPhase = boss.getCombatPhase();
        elapsedTicks = 0;
        impactResolved = false;

        // Khoa tam vung no tai vi tri da du doan nhe. Sau do khong bam theo
        // player nua, nen nguoi choi co the thoat khoi vong canh bao.
        Vec3 movement = target == null ? Vec3.ZERO : target.getDeltaMovement();
        double horizontalSpeed = Math.sqrt(
                movement.x * movement.x + movement.z * movement.z
        );
        if (horizontalSpeed > 0.55D) {
            double scale = 0.55D / horizontalSpeed;
            movement = new Vec3(
                    movement.x * scale,
                    movement.y,
                    movement.z * scale
            );
        }

        impactCenter = target == null
                ? boss.position()
                : target.position().add(
                        movement.x * 3.0D,
                        0.0D,
                        movement.z * 3.0D
                );

        boss.startVoidUltimate(CAST_DURATION_TICKS);
        if (boss.isUltimateCasting()) ArenaResonance.begin(boss, ArenaResonanceProfile.PHASE_ONE_ULTIMATE, impactCenter);
        boss.triggerAnim("attack_controller", "void_annihilation");
        boss.getNavigation().stop();

        if (boss.level() instanceof ServerLevel level && boss.isUltimateCasting()) {
            sendWarning(level, 0);
            level.playSound(
                    null,
                    boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.BEACON_ACTIVATE,
                    SoundSource.HOSTILE,
                    1.7F,
                    0.55F
            );
        }
    }

    @Override
    public boolean canContinueToUse() {
        return boss.isUltimateCasting()
                && boss.isAlive()
                && boss.isPhase2()
                && boss.getCombatPhase() == castPhase
                && (impactResolved || boss.isValidCombatTarget(target))
                && !boss.isAwakening()
                && !ShenronStunHandler.isStunned(boss)
                && elapsedTicks < CAST_DURATION_TICKS;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(boss.level() instanceof ServerLevel level)
                || impactCenter == null) {
            return;
        }

        elapsedTicks++;
        boss.getNavigation().stop();

        if (target != null && target.isAlive()) {
            boss.getLookControl().setLookAt(target, 35.0F, 35.0F);
        }

        if (elapsedTicks < IMPACT_TICK
                && elapsedTicks % WARNING_INTERVAL == 0) {
            sendWarning(level, elapsedTicks);
        }

        if (!impactResolved && elapsedTicks >= IMPACT_TICK) {
            impactResolved = true;
            ArenaResonance.impact(boss, ArenaResonanceProfile.PHASE_ONE_ULTIMATE, impactCenter);
            performImpact(level);
        }
    }

    @Override
    public void stop() {
        if (elapsedTicks > 0 && elapsedTicks < CAST_DURATION_TICKS)
            boss.stopTriggeredAnim("attack_controller", null);
        ArenaResonance.finish(boss, ArenaResonanceProfile.PHASE_ONE_ULTIMATE, impactResolved, 0);
        if (impactCenter != null && boss.level() instanceof ServerLevel level && boss.isUltimateCasting())
            sendWarning(level, -1);
        boss.finishVoidUltimate();
        castPhase = -1;
        target = null;
        impactCenter = null;
        elapsedTicks = 0;
        impactResolved = false;
    }

    private void sendWarning(ServerLevel level, int step) {
        float radius = (float) (boss.isVoidRage() ? RAGE_RADIUS : NORMAL_RADIUS);
        SkillMomentPacket.send(level, SkillMomentPacket.Kind.ULTIMATE_WARN, boss.getId(), boss.socketCastId(),
                step, impactCenter, impactCenter, radius);
    }

    private void performImpact(ServerLevel level) {
        double radius = boss.isVoidRage() ? RAGE_RADIUS : NORMAL_RADIUS;
        float damageMultiplier = boss.isVoidRage() ? 1.75F : 1.55F;

        sendWarning(level, -1);
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.ULTIMATE_IMPACT,
                boss.getId(), impactCenter, impactCenter, (float) radius);
        level.playSound(
                null,
                impactCenter.x, impactCenter.y, impactCenter.z,
                SoundEvents.GENERIC_EXPLODE,
                SoundSource.HOSTILE,
                2.0F,
                0.45F
        );

        AABB area = new AABB(
                impactCenter.x - radius,
                impactCenter.y - 3.0D,
                impactCenter.z - radius,
                impactCenter.x + radius,
                impactCenter.y + 4.5D,
                impactCenter.z + radius
        );

        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class,
                area,
                boss::isValidCombatTarget
        )) {
            double dx = victim.getX() - impactCenter.x;
            double dz = victim.getZ() - impactCenter.z;
            if (dx * dx + dz * dz > radius * radius) {
                continue;
            }

            // Every hostile living target passes through hit() exactly once.
            if (ShenronCombatDamage.hit(
                    boss,
                    victim,
                    ShenronCombatDamage.Kind.VOID_MAGIC,
                    damageMultiplier
            )) {
                victim.knockback(
                        boss.isVoidRage() ? 3.1D : 2.6D,
                        impactCenter.x - victim.getX(),
                        impactCenter.z - victim.getZ()
                );
                victim.hurtMarked = true;
                boss.markSilverAfterglow(victim, 72, boss.isVoidRage() ? 1.4F : 1.1F);
            }
        }
    }
}
