package com.bich.shenron.entity.ai;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.combat.ShenronStunHandler;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.phys.Vec3;

public class ShenronMeleeAttackGoal extends MeleeAttackGoal {

    private final ShenronBossEntity boss;
    private final double basePursuitSpeed;

    public ShenronMeleeAttackGoal(ShenronBossEntity boss, double speed, boolean followTarget) {
        super(boss, speed, followTarget);
        this.boss = boss;
        this.basePursuitSpeed = speed;
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        boolean ready = (boss.isPhase1() || boss.isPhase2())
                ? this.getTicksUntilNextAttack() <= 0
                && boss.distanceToSqr(target) <= 28.0D * 28.0D
                && boss.hasLineOfSight(target)
                : this.canPerformAttack(target);

        if (ready && this.boss.beginComboAttack()) {
            this.resetAttackCooldown();
        }
    }

    @Override
    protected int getAttackInterval() {
        if (boss.isVoidRage()) {
            return 15 + boss.getRandom().nextInt(6);
        }
        return boss.isPhase3() ? 20 : (boss.isPhase2() ? 24 : 32);
    }

    @Override
    public void tick() {
        super.tick();

        LivingEntity target = boss.getTarget();
        if (boss.isAwakening() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting()
                || !boss.isValidCombatTarget(target)) {
            return;
        }

        boss.getLookControl().setLookAt(target, 60.0F, 60.0F);

        if (boss.tickCount % 2 != 0 || boss.distanceToSqr(target) <= 6.25D
                || (!boss.isPhase2() && !boss.hasLineOfSight(target))) {
            return;
        }

        Vec3 movement = target.getDeltaMovement();
        double horizontalSpeed = Math.sqrt(movement.x * movement.x + movement.z * movement.z);
        if (horizontalSpeed > 0.65D) {
            double scale = 0.65D / horizontalSpeed;
            movement = new Vec3(movement.x * scale, movement.y, movement.z * scale);
        }

        double leadTicks = Mth.clamp(boss.distanceTo(target) * 0.45D, 2.0D, 6.0D);
        Vec3 predictedPosition = target.position().add(
                movement.x * leadTicks, 0.0D, movement.z * leadTicks);

        // Phase/sundered-Ether movement bonuses are applied once on attributes.
        double pursuitMultiplier = 1.0D;

        // Only an actually airborne boss needs an aerial waypoint. Phase 2/3
        // can now fight on foot without asking ground navigation to path in mid-air.
        double pursuitY = boss.isAirborne()
                ? Mth.clamp(target.getY() + Math.max(2.8D, target.getBbHeight() + 1.2D),
                        boss.level().getMinBuildHeight() + 2.0D,
                        boss.level().getMaxBuildHeight() - 4.0D)
                : target.getY();

        boss.getNavigation().moveTo(predictedPosition.x, pursuitY,
                predictedPosition.z, basePursuitSpeed * pursuitMultiplier);
    }

    @Override
    public boolean canUse() {
        if (boss.isAwakening() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting()
                || ShenronStunHandler.isStunned(boss)) {
            return false;
        }
        return super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        if (boss.isAwakening() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting()
                || ShenronStunHandler.isStunned(boss)) {
            return false;
        }
        return super.canContinueToUse();
    }
}
