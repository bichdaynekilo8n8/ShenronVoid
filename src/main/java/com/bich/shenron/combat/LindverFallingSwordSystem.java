package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverFallingSwordEntity;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.joml.Vector3f;

/**
 * Skill 6 (400 AI weight): manifest one giant 3D sword for 120 world ticks,
 * then lock the drop point and stab downward. One 10x10 horizontal AoE hit:
 * physical 120 + 10% victim Max HP, magic 12% victim Max HP, plus a launch.
 * No steering during the fall, no block damage and no duplicated hitboxes.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverFallingSwordSystem {
    public static final int SELECTION_WEIGHT = 400;
    public static final double CHARGE_TICKS = 120.0D;
    public static final double FINISH_TICK = 150.0D;
    private static final double HALF_IMPACT_WIDTH = 5.0D;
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
        // Check from just above the target's feet so a low ceiling cannot
        // hide inside the untested gap above its head.
        Vec3 bottom = aim.add(0.0D, 0.2D, 0.0D);
        Vec3 top = aim.add(0.0D, LindverFallingSwordEntity.ROOT_OFFSET + 1.0D, 0.0D);
        if (!level.hasChunkAt(BlockPos.containing(top))
                || top.y >= level.getMaxBuildHeight() - 1) return false;
        return level.clip(new ClipContext(bottom, top,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getType() == HitResult.Type.MISS;
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverTacticalAI.isEnemy(level, caster, target)
                || caster.distanceToSqr(target) > 36.0D * 36.0D
                || !caster.hasLineOfSight(target) || isActive(caster)) return 0;
        return hasCastingSpace(level, caster, target.position()) ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (selectionWeight(level, caster, target) == 0) return false;
        LindverFallingSwordEntity sword = LindverFallingSwordEntity.summon(
                level, caster, target.position());
        if (sword == null) return false;
        CompoundTag data = caster.getPersistentData();
        data.putBoolean(ACTIVE, true);
        data.putInt(CAST, data.getInt(CAST) + 1);
        data.putInt(SWORD_ID, sword.getId());
        caster.getNavigation().stop();
        caster.setCombatAnimationActive(false);
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 1.5F, 0.55F);
        return true;
    }

    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        Entity found = level.getEntity(caster.getPersistentData().getInt(SWORD_ID));
        if (!(found instanceof LindverFallingSwordEntity sword)
                || !sword.isOwnedBy(caster)) {
            finish(level, caster);
            return;
        }
        if (previous < CHARGE_TICKS) {
            // While charging, its telegraph may FOLLOW a moving target.
            // From the release tick onward the drop is fully LOCKED.
            Vec3 aim = target.position();
            if (hasCastingSpace(level, caster, aim)) sword.chargeAt(aim, elapsed / CHARGE_TICKS);
            else sword.chargeAt(sword.getAim(), elapsed / CHARGE_TICKS);
            if (caster.tickCount % 3 == 0) {
                Vec3 center = sword.position().add(0.0D, -3.0D, 0.0D);
                level.sendParticles(CHARGE_COLOR, center.x, center.y, center.z,
                        12, 2.1D, 2.5D, 2.1D, 0.03D);
                level.sendParticles(ParticleTypes.ENCHANT,
                        center.x, center.y, center.z, 9,
                        2.5D, 2.0D, 2.5D, 0.02D);
                // Lindver is visibly channeling rather than simply idling
                // while the giant blade forms over its victim.
                level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        caster.getX(), caster.getY() + 1.35D, caster.getZ(),
                        9, 0.7D, 0.85D, 0.7D, 0.025D);
            }
        }
        if (previous < CHARGE_TICKS && elapsed >= CHARGE_TICKS) {
            sword.release(level);
            level.playSound(null, sword.getX(), sword.getY(), sword.getZ(),
                    SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.HOSTILE, 2.0F, 0.65F);
        }
    }

    /** Called once by the falling visual when the blade makes contact. */
    public static void impact(ServerLevel level, LindverEntity caster, Vec3 point) {
        CompoundTag cast = caster.getPersistentData();
        if (!isActive(caster)) return;
        AABB area = new AABB(point.x - HALF_IMPACT_WIDTH, point.y - 5.0D,
                point.z - HALF_IMPACT_WIDTH, point.x + HALF_IMPACT_WIDTH,
                point.y + 5.0D, point.z + HALF_IMPACT_WIDTH);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                possible -> LindverTacticalAI.isEnemy(level, caster, possible))) {
            // An exact 10x10 X/Z square with a 10-block-high hit column.
            if (Math.abs(victim.getX() - point.x) > HALF_IMPACT_WIDTH
                    || Math.abs(victim.getZ() - point.z) > HALF_IMPACT_WIDTH) continue;
            Vec3 from = point.add(0.0D, 0.3D, 0.0D);
            Vec3 to = victim.getBoundingBox().getCenter();
            if (level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                    .getType() != HitResult.Type.MISS) continue;
            double maxHp = Math.max(0.0D, victim.getMaxHealth());
            float physical = (float) Math.min(Float.MAX_VALUE, 120.0D + 0.10D * maxHp);
            float magic = (float) Math.min(Float.MAX_VALUE, 0.12D * maxHp);
            int oldFrames = victim.invulnerableTime;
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
            if (!hitPhysical && !hitMagic) continue;
            if (cast.getInt(REWARDED) != cast.getInt(CAST)) {
                cast.putInt(REWARDED, cast.getInt(CAST));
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
        // Never call explode()/destroyBlock(): fully cosmetic shockwave.
        level.sendParticles(ParticleTypes.EXPLOSION,
                point.x, point.y + 0.2D, point.z, 10, 1.6D, 0.1D, 1.6D, 0.1D);
        level.sendParticles(IMPACT_COLOR,
                point.x, point.y + 0.45D, point.z, 95, 4.6D, 0.65D, 4.6D, 0.12D);
        level.sendParticles(ParticleTypes.CLOUD,
                point.x, point.y + 0.35D, point.z, 65, 4.6D, 0.32D, 4.6D, 0.14D);
        level.playSound(null, point.x, point.y, point.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.0F, 0.58F);
    }

    /** Cleanup on a finished or interrupted channel; keep the short fadeout. */
    public static void finish(ServerLevel level, LindverEntity caster) {
        CompoundTag data = caster.getPersistentData();
        if (data.contains(SWORD_ID)) {
            Entity entity = level.getEntity(data.getInt(SWORD_ID));
            if (entity instanceof LindverFallingSwordEntity sword
                    && sword.isOwnedBy(caster) && !sword.hasImpacted())
                sword.discard();
        }
        data.remove(ACTIVE);
        data.remove(SWORD_ID);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof LindverEntity caster
                && caster.level() instanceof ServerLevel server && isActive(caster))
            finish(server, caster);
    }
}
