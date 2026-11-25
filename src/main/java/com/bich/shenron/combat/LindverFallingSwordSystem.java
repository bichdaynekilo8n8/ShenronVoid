package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Skill 6 (400 AI weight): manifest one giant 3D sword for 120 world ticks,
 * then lock the drop point and stab downward. One 10x10 horizontal AoE hit:
 * physical 120 + 10% victim Max HP, magic 12% victim Max HP, plus a launch.
 * No steering during the fall, no block damage and no duplicated hitboxes.
 */
public final class LindverFallingSwordSystem {
    public static final int SELECTION_WEIGHT = 400;
    public static final double CHARGE_TICKS = 120.0D;
    public static final double FINISH_TICK = 150.0D;
    private static final double HALF_IMPACT_WIDTH = 5.0D;
    private static final String SWORD_UUID = "ShenronVoidLindverFallingSwordUUID";
    private static final String IMPACTED = "ShenronVoidLindverFallingSwordImpactDone";
    private static final String ACTIVE = "ShenronVoidLindverFallingSwordActive";
    private static final String SWORD_ID = "ShenronVoidLindverFallingSwordId";
    private static final String CAST = "ShenronVoidLindverFallingSwordCast";
    private static final String REWARDED = "ShenronVoidLindverFallingSwordRewarded";
    private static final DustParticleOptions CHARGE_COLOR = new DustParticleOptions(
            new Vector3f(0.58F, 0.23F, 0.90F), 1.5F);
    private static final DustParticleOptions IMPACT_COLOR = new DustParticleOptions(
            new Vector3f(0.88F, 0.76F, 1.0F), 1.9F);

    private LindverFallingSwordSystem() { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    /** Enough vertical headroom for the sword to form above the enemy. */
    private static boolean hasCastingSpace(ServerLevel level, LindverEntity caster, Vec3 aim) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster)) return true;
        // Geometry audit: the +Y blade is 6.7 blocks; the hilt extends -2.40625.
        // Check the full swept column, including the hilt above the root after inversion.
        double halfWidth = 1.544D * LindverFallingSwordEntity.FULL_SCALE;
        double halfDepth = 0.344D * LindverFallingSwordEntity.FULL_SCALE;
        AABB column = new AABB(aim.x - halfWidth, aim.y + 0.2D, aim.z - halfDepth,
                aim.x + halfWidth, aim.y + LindverFallingSwordEntity.ROOT_OFFSET
                        + 2.40625D * LindverFallingSwordEntity.FULL_SCALE, aim.z + halfDepth);
        return LindverMidSkillSupport.blocksClear(level, column);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverCombatController.canBeginMidSkill(level, caster, 6)
                || !LindverTacticalAI.isEnemy(level, caster, target)
                || caster.distanceToSqr(target) > 36.0D * 36.0D
                || !caster.hasLineOfSight(target) || isActive(caster)) return 0;
        return hasCastingSpace(level, caster, target.position()) ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level, caster, target) == 0) return false;
        int castNumber = caster.getPersistentData().getInt(CAST) + 1;
        LindverFallingSwordEntity sword = LindverFallingSwordEntity.summon(
                level, caster, target.position(), castNumber);
        if (sword == null) return false;
        CompoundTag data = caster.getPersistentData();
        data.putBoolean(ACTIVE, true);
        data.putInt(CAST, castNumber);
        data.putUUID(SWORD_UUID, sword.getUUID());
        data.putBoolean(IMPACTED, false);
        data.putInt(SWORD_ID, sword.getId());
        caster.getNavigation().stop();
        caster.setCombatAnimationActive(true);
        caster.setMidSkillPose(LindverMidSkillRules.FALL_CHARGE);
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 1.5F, 0.55F);
        return true;
    }

    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        if (!LindverMidSkillSupport.validCaster(level, caster, target)) { finish(level, caster); return; }
        Entity found = caster.getPersistentData().hasUUID(SWORD_UUID)?level.getEntity(caster.getPersistentData().getUUID(SWORD_UUID)):null;
        if (!(found instanceof LindverFallingSwordEntity sword)
                || !sword.isOwnedBy(caster)) {
            finish(level, caster);
            return;
        }
        if (previous < CHARGE_TICKS) {
            // While charging, its telegraph may FOLLOW a moving target.
            // From the release tick onward the drop is fully LOCKED.
            Vec3 aim = target.position();
            if(LindverTacticalAI.adaptive(caster)&&previous>=CHARGE_TICKS-LindverSkillSelectionRules.FALL_WARNING_TICKS)aim=sword.getAim();
            boolean releaseFrame = elapsed >= CHARGE_TICKS;
            if ((caster.tickCount % 3 == 0 || releaseFrame) && hasCastingSpace(level, caster, aim))
                sword.chargeAt(aim, elapsed / CHARGE_TICKS);
            else sword.chargeAt(sword.getAim(), elapsed / CHARGE_TICKS);
            if (releaseFrame && !hasCastingSpace(level, caster, sword.getAim())) {
                finish(level, caster);
                return;
            }
            if (elapsed >= CHARGE_TICKS - 10.0D)
                caster.setMidSkillPose(LindverMidSkillRules.FALL_RELEASE);
            if (caster.tickCount % 4 == 0) {
                float visualScale = LindverWeaponDefinition.chargeScale(
                        sword.getChargeProgress(), LindverFallingSwordEntity.FULL_SCALE);
                Vec3 center = sword.position().add(0.0D,
                        LindverWeaponDefinition.fallingCenterOffset(visualScale), 0.0D);
                level.sendParticles(CHARGE_COLOR, center.x, center.y, center.z,
                        8, 2.1D, 2.5D, 2.1D, 0.03D);
                level.sendParticles(ParticleTypes.ENCHANT,
                        center.x, center.y, center.z, 6,
                        2.5D, 2.0D, 2.5D, 0.02D);
                // Lindver is visibly channeling rather than simply idling
                // while the giant blade forms over its victim.
                level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        caster.getX(), caster.getY() + 1.35D, caster.getZ(),
                        5, 0.7D, 0.85D, 0.7D, 0.025D);
            }
        }
        if (caster.tickCount % 8 == 0 && previous < CHARGE_TICKS) {
            Vec3 mark = sword.getAim();
            for (int i = 0; i < 12; i++) {
                int side = i / 3;
                double along = (i % 3) / 3.0D * 10.0D - 5.0D;
                double x = side == 0 ? along : side == 1 ? 5 : side == 2 ? -along : -5;
                double z = side == 0 ? -5 : side == 1 ? along : side == 2 ? 5 : -along;
                level.sendParticles(CHARGE_COLOR, mark.x + x, mark.y + 0.12D, mark.z + z,
                        1, 0, 0, 0, 0);
            }
        }
        if (previous < CHARGE_TICKS && elapsed >= CHARGE_TICKS) {
            sword.release(level);
            LindverCombatController.recordNativeRelease(caster,6);
            level.playSound(null, sword.getX(), sword.getY(), sword.getZ(),
                    SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 2.0F, 0.65F);
        }
    }

    /** Called once by the falling visual when the blade makes contact. */
    public static void impact(ServerLevel level, LindverEntity caster, Vec3 point,
                              int castNumber, java.util.UUID swordUUID) {
        CompoundTag cast = caster.getPersistentData();
        if (!caster.isAlive() || caster.isRemoved()||caster.level() != level
                ||!(level.getEntity(swordUUID) instanceof LindverFallingSwordEntity sword)
                ||!sword.isOwnedBy(caster)||sword.getCastNumber()!=castNumber||!sword.claimImpactDamage())return;
        if (cast.getInt(CAST) == castNumber) ArenaResonance.impact(caster, ArenaResonanceProfile.LINDVER_FALLING_SWORD, point);
        if(cast.getInt(CAST)==castNumber){
            cast.putBoolean(IMPACTED,true);
            if(isActive(caster))caster.setMidSkillPose(LindverMidSkillRules.FALL_RELEASE);
        }
        AABB area = new AABB(point.x - HALF_IMPACT_WIDTH, point.y - 5.0D,
                point.z - HALF_IMPACT_WIDTH, point.x + HALF_IMPACT_WIDTH,
                point.y + 5.0D, point.z + HALF_IMPACT_WIDTH);
        int targetCount=0,blocked=0;double attempted=0,applied=0;
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                possible -> LindverTacticalAI.isEnemy(level, caster, possible))) {
            // An exact 10x10 X/Z square with a 10-block-high hit column.
            targetCount++;
            Vec3 from = point.add(0.0D, 0.3D, 0.0D);
            Vec3 to = victim.getBoundingBox().getCenter();
            if (level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                    .getType() != HitResult.Type.MISS){blocked++;continue;}
            double maxHp = Math.max(0.0D, victim.getMaxHealth());
            float physical = (float) Math.min(Float.MAX_VALUE, 120.0D + 0.10D * maxHp);
            float magic = (float) Math.min(Float.MAX_VALUE, 0.12D * maxHp);
            int oldFrames = victim.invulnerableTime;
            double before=victim.getHealth()+victim.getAbsorptionAmount();attempted+=physical+magic;
            boolean hitPhysical;
            boolean hitMagic = false;
            try {
                victim.invulnerableTime = 0;
                hitPhysical = LindverCombatController.dealAttributedPhysicalDamage(
                        caster, victim, physical);
                // Two separately attributed damage types. Vanilla damage
                // i-frames must not silently cancel the magic component.
                if (victim.isAlive() && magic > 0.0F) {
                    victim.invulnerableTime = 0;
                    hitMagic = LindverCombatController.dealAttributedDamage(caster,
                            victim, caster.damageSources().source(DamageTypes.MAGIC, caster), magic);
                }
            } finally {
                victim.invulnerableTime = Math.max(oldFrames, victim.invulnerableTime);
            }
            double actual=Math.max(0,before-victim.getHealth()-victim.getAbsorptionAmount());applied+=actual;
            if(actual<=0)continue;
            if (cast.getInt(CAST)==castNumber&&cast.getInt(REWARDED)!=castNumber) {
                cast.putInt(REWARDED,castNumber);
                LindverRageSystem.onSkillHit(caster);
            }
            Vec3 velocity = victim.getDeltaMovement();
            victim.setDeltaMovement(velocity.x * 0.6D,
                    Math.max(1.15D, velocity.y + 1.05D), velocity.z * 0.6D);
            victim.hurtMarked = true;
            Vec3 at = victim.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z,
                    25, 0.5D, 0.8D, 0.5D, 0.12D);
        }
        com.bich.shenron.ShenronMod.LOGGER.debug("[Skill] skillId=L6 castId={} phase={} caster={} target=area state=IMPACT reason={} targetCount={} blockedReason=occlusion:{} damageAttempted={} damageApplied={}",
                castNumber,caster.isPhaseFourBoss()?4:0,caster.getUUID(),applied>0?"hit":"miss_or_blocked",targetCount,blocked,attempted,applied);
        // Never call explode()/destroyBlock(): fully cosmetic shockwave.
        level.sendParticles(ParticleTypes.EXPLOSION,
                point.x, point.y + 0.2D, point.z, 10, 1.6D, 0.1D, 1.6D, 0.1D);
        level.sendParticles(IMPACT_COLOR,
                point.x, point.y + 0.45D, point.z, 72, 4.6D, 0.65D, 4.6D, 0.12D);
        level.sendParticles(ParticleTypes.CLOUD,
                point.x, point.y + 0.35D, point.z, 40, 4.6D, 0.32D, 4.6D, 0.14D);
        level.playSound(null, point.x, point.y, point.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.0F, 0.58F);
    }

    /** Cleanup on a finished or interrupted channel; keep the short fadeout. */
    public static void finish(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (data.hasUUID(SWORD_UUID) || data.contains(SWORD_ID)) {
            Entity entity = data.hasUUID(SWORD_UUID) ? level.getEntity(data.getUUID(SWORD_UUID))
                    : level.getEntity(data.getInt(SWORD_ID));
            if (entity instanceof LindverFallingSwordEntity sword
                    && sword.isOwnedBy(caster) && !sword.hasImpacted()&&!sword.isDropping())
                sword.discard();
        }
        data.remove(ACTIVE);
        data.remove(SWORD_ID);
        data.remove(SWORD_UUID);
        data.remove(IMPACTED);
        caster.setMidSkillPose(LindverMidSkillRules.NONE);
    }

    public static void cancel(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (data.hasUUID(SWORD_UUID) && level.getEntity(data.getUUID(SWORD_UUID)) instanceof LindverFallingSwordEntity sword
                && sword.isOwnedBy(caster)) sword.discard();
        finish(level, caster);
    }

}
