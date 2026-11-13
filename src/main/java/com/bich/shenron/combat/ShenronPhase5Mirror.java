package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Phase-5 skill 25: one full-strength, invulnerable 60-second duplicate. */
public final class ShenronPhase5Mirror {
    public static final int LIFETIME_TICKS = 1200;
    private static final String ACTIVE = "ShenronVoidPhase5MirrorActive";
    private static final String UNTIL = "ShenronVoidPhase5MirrorUntil";

    private ShenronPhase5Mirror() { }

    public static boolean canSummon(ShenronBossEntity original) {
        if (com.bich.shenron.command.ForceSkillTest.active(original)) return true;
        if (original == null || !(original.level() instanceof ServerLevel level)
                || !original.isAlive() || original.isRemoved() || !original.isPhase5()
                || !original.canUseFullPhase5Skills() || original.isFinalRage()
                || original.isShadowClone() || original.isAwakening()
                || original.isDeathCharging() || original.isDeathLanding()
                || original.isDeathCinematic()) return false;
        CompoundTag state = original.getPersistentData();
        if (!state.hasUUID(ACTIVE)) return true;
        Entity last = level.getEntity(state.getUUID(ACTIVE));
        if (last instanceof ShenronBossEntity mirror && mirror.isPhase5Mirror()
                && mirror.isAlive() && !mirror.isRemoved()) return false;
        // An unloaded duplicate may return before its lease ends.
        return last != null || level.getGameTime() >= state.getLong(UNTIL);
    }

    public static boolean summon(ServerLevel level, ShenronBossEntity original, LivingEntity target) {
        if (original.level() != level || !canSummon(original)
                || !original.isValidCombatTarget(target)) return false;
        ShenronBossEntity mirror = ModEntities.SHENRON.get().create(level);
        if (mirror == null) return false;

        boolean placed = false;
        for (int attempt = 0; attempt < 24 && !placed; attempt++) {
            double angle = (attempt / 12.0D) * Math.PI * 2.0D;
            double radius = attempt < 12 ? 4.5D : 6.5D;
            double x = original.getX() + Math.cos(angle) * radius;
            double z = original.getZ() + Math.sin(angle) * radius;
            for (int dy : new int[]{1, 2, 0, -1, 3}) {
                double y = original.getY() + dy;
                BlockPos pos = BlockPos.containing(x, y, z);
                if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
                mirror.moveTo(x, y, z, original.getYRot(), original.getXRot());
                if (!level.noCollision(mirror)) continue;
                placed = true;
                break;
            }
        }
        if (!placed) return false;

        long until = level.getGameTime() + LIFETIME_TICKS;
        mirror.initializePhase5Mirror(original, target, until);
        if (!mirror.isPhase5Mirror() || !level.noCollision(mirror)
                || !level.addFreshEntity(mirror)) return false;
        CompoundTag state = original.getPersistentData();
        state.putUUID(ACTIVE, mirror.getUUID());
        state.putLong(UNTIL, until);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                mirror.getX(), mirror.getY() + 1.5D, mirror.getZ(),
                68, 0.9D, 1.35D, 0.9D, 0.08D);
        level.sendParticles(ParticleTypes.FLASH,
                mirror.getX(), mirror.getY() + 1.3D, mirror.getZ(),
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.playSound(null, mirror.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.HOSTILE, 1.5F, 0.65F);
        return true;
    }

    /** Released only when the actual summoned entity is destroyed or expires. */
    public static void release(ShenronBossEntity mirror) {
        if (mirror == null || !mirror.isPhase5Mirror()
                || !(mirror.level() instanceof ServerLevel level)) return;
        if (mirror.getShadowOwnerUUID() == null) return;
        Entity entity = level.getEntity(mirror.getShadowOwnerUUID());
        if (!(entity instanceof ShenronBossEntity original)) return;
        CompoundTag state = original.getPersistentData();
        if (state.hasUUID(ACTIVE) && state.getUUID(ACTIVE).equals(mirror.getUUID())) {
            state.remove(ACTIVE);
            state.remove(UNTIL);
        }
    }

    /** Both combat brains read the other's current active cast before choosing. */
    public static boolean conflicts(ShenronBossEntity caster, String skillName) {
        if (caster == null || skillName == null || !(caster.level() instanceof ServerLevel level)
                || !caster.isPhase5()) return false;
        ShenronBossEntity other = null;
        if (caster.isPhase5Mirror()) {
            if (caster.getShadowOwnerUUID() == null) return false;
            Entity owner = level.getEntity(caster.getShadowOwnerUUID());
            if (owner instanceof ShenronBossEntity original && original.isAlive()) other = original;
        } else if (!caster.isShadowClone()) {
            CompoundTag state = caster.getPersistentData();
            if (state.hasUUID(ACTIVE)) {
                Entity found = level.getEntity(state.getUUID(ACTIVE));
                if (found instanceof ShenronBossEntity mirror && mirror.isPhase5Mirror()
                        && mirror.isAlive()) other = mirror;
            }
        }
        if (other == null) return false;
        if ("ABSOLUTE_COMMAND".equals(skillName) && ShenronAbsoluteCommand.casting(other)) return true;
        if ("TEMPORAL_DOMINION".equals(skillName)
                && com.bich.shenron.temporal.TemporalDominion.active(other)) return true;
        if ("ORBITAL_SHIELDS".equals(skillName) && other.hasOrbitalShields()) return true;
        if ("TEMPORAL_DOMAIN".equals(skillName) && com.bich.shenron.temporal.TemporalDomain.active(other)) return true;
        // Skill 26 continues after its summoning pose has released the combat Goal.
        if ("REALITY_INVERSION".equals(skillName) && RealityInversion.active(other)) return true;
        if ("ABYSS_VORTEX".equals(skillName) && ShenronAbyssVortex.active(other)) return true;
        if ("METEOR_SHOWER".equals(skillName) && ShenronPhase5MeteorShower.active(other)) return true;
        String sibling = ShenronPhase2CombatGoal.getActiveSkillName(other);
        return ShenronPhase5Rules.sameMirrorSkill(skillName, sibling);
    }
}
