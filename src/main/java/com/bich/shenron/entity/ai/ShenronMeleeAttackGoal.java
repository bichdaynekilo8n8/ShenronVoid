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
    private int nextTacticalMoveTick;
    private int orbitDirection = 1;
    private int stalledTicks;
    private double lastTrackedDistance = Double.MAX_VALUE;
    private Vec3 lastTrackedPosition;
    private int nextTacticalAttackTick;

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
        if (boss.isFinalRage()) return 1;
        if (boss.isVoidRage()) {
            return 10 + boss.getRandom().nextInt(3);
        }
        return boss.isPhase3() ? 12 : (boss.isPhase2() ? 14 : 16);
    }

    @Override
    public void tick() {
        boolean tactical = ShenronTacticalRules.enabled(boss.getCombatPhase())||boss.usesPhase5Tactics();

        LivingEntity target = boss.getTarget();
        if (boss.isRestorationLocked() || boss.isAwakening() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting()
                || (tactical && ShenronStunHandler.isStunned(boss))
                || !boss.isValidCombatTarget(target)) {
            return;
        }

        if (boss.isBasicAttackMovementLocked()) { boss.getNavigation().stop(); return; }
        if (!tactical) {
            // Vanilla pursuit and the custom orbit must never enqueue paths together.
            if (!boss.isAirborne()) super.tick();
            else checkAndPerformAttack(target);
            return;
        }
        boss.getLookControl().setLookAt(target,boss.isPhase1()?(float)ShenronPhase1TacticalRules.TURN_RATE:35F,35F);
        if (tactical) {
            if (boss.tickCount >= nextTacticalAttackTick
                    && boss.distanceToSqr(target) <= 28.0D * 28.0D
                    && boss.hasLineOfSight(target) && boss.beginComboAttack()) {
                nextTacticalAttackTick = boss.tickCount + getAttackInterval();
            }
            if (boss.isBasicAttackMovementLocked()) { boss.getNavigation().stop(); return; }
            // The flight brain runs after goals; it alone owns aerial navigation.
            if (boss.isAirborne()) return;
        }

        Vec3 movement = target.getDeltaMovement();
        double horizontalSpeed = Math.sqrt(movement.x * movement.x + movement.z * movement.z);
        if (horizontalSpeed > 0.65D) {
            double scale = 0.65D / horizontalSpeed;
            movement = new Vec3(movement.x * scale, movement.y, movement.z * scale);
        }

        double distance = boss.distanceTo(target);
        if (distance > 8.0D && !boss.getNavigation().isDone()
                && (tactical ? lastTrackedPosition != null
                    && boss.position().distanceToSqr(lastTrackedPosition) < 0.001D
                    : Math.abs(distance - lastTrackedDistance) < 0.035D)) {
            stalledTicks = Math.min(40, stalledTicks + 1);
        } else {
            stalledTicks = Math.max(0, stalledTicks - 2);
        }
        lastTrackedDistance = distance;
        lastTrackedPosition = boss.position();

        if (boss.tickCount < nextTacticalMoveTick
                && (tactical || !boss.getNavigation().isDone())) return;
        if (stalledTicks >= 18) {
            orbitDirection = -orbitDirection;
            boss.getNavigation().stop();
            stalledTicks = 0;
        }

        boolean limitedPrediction=boss.isPhase1()||boss.usesTacticalController();
        if(boss.usesTacticalController()&&(!boss.hasLineOfSight(target)||!Double.isFinite(movement.lengthSqr())))movement=Vec3.ZERO;
        double leadTicks = limitedPrediction?Math.min(ShenronPhase1TacticalRules.MAX_LEAD,distance*.2)
                :Mth.clamp(distance * 0.38D, 1.5D, 6.0D);
        if(limitedPrediction&&movement.horizontalDistanceSqr()*leadTicks*leadTicks>
                ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE*ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE)
            movement=movement.normalize().scale(ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE/Math.max(.01,leadTicks));
        Vec3 predictedPosition = target.position().add(
                movement.x * leadTicks, 0.0D, movement.z * leadTicks);
        if(boss.isPhase1()&&!boss.hasLineOfSight(target)&&boss.getPhase1LastSeen()!=null)
            predictedPosition=boss.getPhase1LastSeen();
        if(boss.usesTacticalController()&&!boss.hasLineOfSight(target)&&boss.getPhase2LastSeen()!=null)
            predictedPosition=boss.getPhase2LastSeen();

        // Phase/sundered-Ether movement bonuses are applied once on attributes.
        double pursuitMultiplier = 1.0D;

        // Only an actually airborne boss needs an aerial waypoint. Phase 2/3
        // can now fight on foot without asking ground navigation to path in mid-air.
        double pursuitY = boss.isAirborne()
                ? Mth.clamp(target.getY() + Math.max(2.8D, target.getBbHeight() + 1.2D),
                        boss.level().getMinBuildHeight() + 2.0D,
                        boss.level().getMaxBuildHeight() - 4.0D)
                : boss.isPhase1()?predictedPosition.y:target.getY();

        Vec3 fromTarget = boss.position().subtract(predictedPosition);
        double horizontal = Math.hypot(fromTarget.x, fromTarget.z);
        if (horizontal < 0.01D) {
            Vec3 look = target.getLookAngle();
            fromTarget = new Vec3(-look.x, 0.0D, -look.z);
            horizontal = Math.max(0.01D, Math.hypot(fromTarget.x, fromTarget.z));
        }
        double radialX = fromTarget.x / horizontal;
        double radialZ = fromTarget.z / horizontal;
        double tangentX = -radialZ * orbitDirection;
        double tangentZ = radialX * orbitDirection;
        double desiredRange = boss.isPhase1() ? 3.35D : 5.25D;
        if (tactical) desiredRange = boss.hasTacticalSlashRequest() ? 2.2D
                : ShenronTacticalRules.desiredGroundRange(boss.getCombatPhase(),
                    boss.getShieldRatio(), boss.getCombatMemory().profile(target.getUUID(), boss.tickCount));
        if(boss.isPhase1())desiredRange=boss.getPhase1Brain().desiredRange();
        if(boss.usesTacticalController())desiredRange=boss.getCombatBrain().desiredRange();
        double moveX;
        double moveZ;

        if (distance < desiredRange - 1.0D) {
            moveX = boss.getX() + radialX * 2.4D + tangentX * 1.2D;
            moveZ = boss.getZ() + radialZ * 2.4D + tangentZ * 1.2D;
        } else if (distance <= desiredRange + 1.6D
                && Math.abs(boss.getY() - target.getY()) < 2.0D) {
            moveX = predictedPosition.x + radialX * desiredRange + tangentX * 2.2D;
            moveZ = predictedPosition.z + radialZ * desiredRange + tangentZ * 2.2D;
        } else {
            moveX = predictedPosition.x + radialX * desiredRange + tangentX * 0.7D;
            moveZ = predictedPosition.z + radialZ * desiredRange + tangentZ * 0.7D;
        }

        if (tactical && boss.hasTacticalSlashRequest()) {
            moveX = predictedPosition.x + radialX * 1.7D;
            moveZ = predictedPosition.z + radialZ * 1.7D;
        }
        if(boss.isPhase1()&&boss.getPhase1Brain().state()==ShenronPhase1TacticalRules.State.REPOSITION){
            moveX=boss.getX()+tangentX*2.2D+radialX*.8D;
            moveZ=boss.getZ()+tangentZ*2.2D+radialZ*.8D;
        }else if(boss.isPhase1()){
            // The shared 2.2-block orbit tangent sits outside vanilla's melee box.
            // Approach a real melee position; larger sidesteps belong to REPOSITION.
            moveX=predictedPosition.x+radialX*desiredRange+tangentX*ShenronPhase1TacticalRules.STRAFE_STEP;
            moveZ=predictedPosition.z+radialZ*desiredRange+tangentZ*ShenronPhase1TacticalRules.STRAFE_STEP;
        }
        if(boss.usesTacticalController()&&!boss.getCombatBrain().opportunity.positioning()
                &&boss.getCombatBrain().state()==ShenronPhase1TacticalRules.State.REPOSITION){
            moveX=boss.getX()+tangentX*2.2+radialX;
            moveZ=boss.getZ()+tangentZ*2.2+radialZ;
        }else if(boss.usesTacticalController()&&(boss.getCombatBrain().opportunity.positioning()
                ||boss.getCombatBrain().strategy()==ShenronTacticalRules.Strategy.PRESSURE)){
            moveX=predictedPosition.x+radialX*desiredRange+tangentX*ShenronPhase1TacticalRules.STRAFE_STEP;
            moveZ=predictedPosition.z+radialZ*desiredRange+tangentZ*ShenronPhase1TacticalRules.STRAFE_STEP;
        }
        boolean path = boss.isPhase1()&&desiredRange<=ShenronPhase1TacticalRules.MELEE_SPACING
                &&!boss.isWithinMeleeAttackRange(target)
                ?boss.getNavigation().moveTo(target,basePursuitSpeed)
                :boss.getNavigation().moveTo(moveX,pursuitY,moveZ,basePursuitSpeed*pursuitMultiplier);
        if (tactical && !path && (!boss.isPhase1()||boss.hasLineOfSight(target))) {
            // Let the ground pathfinder route around the actual obstacle rather
            // than constantly retrying an unreachable orbit waypoint.
            boss.getNavigation().moveTo(target, basePursuitSpeed);
            orbitDirection = -orbitDirection;
        }
        nextTacticalMoveTick = boss.tickCount + 5 + boss.getRandom().nextInt(4);
    }

    @Override
    public void stop() {
        super.stop();
        nextTacticalMoveTick = 0;
        stalledTicks = 0;
        lastTrackedDistance = Double.MAX_VALUE;
        lastTrackedPosition = null;
    }

    @Override
    public boolean canUse() {
        if (boss.isRestorationLocked() || boss.isAwakening() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting()
                || ShenronStunHandler.isStunned(boss)) {
            return false;
        }
        if (ShenronTacticalRules.enabled(boss.getCombatPhase()))
            return boss.isValidCombatTarget(boss.getTarget())
                    && boss.distanceToSqr(boss.getTarget()) <= 96.0D * 96.0D;
        return super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        if (boss.isRestorationLocked() || boss.isAwakening() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting()
                || ShenronStunHandler.isStunned(boss)) {
            return false;
        }
        if (ShenronTacticalRules.enabled(boss.getCombatPhase()))
            return boss.isValidCombatTarget(boss.getTarget())
                    && boss.distanceToSqr(boss.getTarget()) <= 96.0D * 96.0D;
        return super.canContinueToUse();
    }
}
