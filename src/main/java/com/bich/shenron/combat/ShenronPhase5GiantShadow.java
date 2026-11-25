package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** One tracked, stationary apparition; never creates a second boss/AI/health pool. */
public final class ShenronPhase5GiantShadow {
    private static final String ACTIVE = "ShenronVoidP5GiantShadowActive";
    private static final String UNTIL = "ShenronVoidP5GiantShadowUntil";
    private ShenronPhase5GiantShadow() { }

    public static boolean canSummon(ShenronBossEntity owner) {
        if (com.bich.shenron.command.ForceSkillTest.active(owner)) return true;
        if (!(owner.level() instanceof ServerLevel level) || !owner.isAlive()
                || owner.isRemoved() || !owner.canUseFullPhase5Skills() || owner.isAwakening()
                || owner.isDeathCharging() || owner.isDeathCinematic() || owner.isDeathLanding()) return false;
        CompoundTag data = owner.getPersistentData();
        if (!data.hasUUID(ACTIVE)) return true;
        Entity previous = level.getEntity(data.getUUID(ACTIVE));
        if (previous instanceof ShenronGiantShadowEntity shadow && !shadow.isRemoved()
                && shadow.isOwnedBy(owner)) return false;
        // Do not replace an unloaded apparition while its original cast is live.
        return previous != null || level.getGameTime() >= data.getLong(UNTIL);
    }

    public static boolean summon(ServerLevel level, ShenronBossEntity owner, LivingEntity target) {
        if (owner.level() != level || !canSummon(owner) || !owner.isValidCombatTarget(target)) return false;
        ShenronGiantShadowEntity shadow = ModEntities.GIANT_SHADOW.get().create(level);
        if (shadow == null) return false;
        shadow.initialize(owner, target);
        if (!level.addFreshEntity(AltarEncounter.inherit(owner, shadow))) return false;
        ArenaResonance.impact(owner, ArenaResonanceProfile.GIANT_SHADOW, shadow.position());
        owner.getPersistentData().putUUID(ACTIVE, shadow.getUUID());
        owner.getPersistentData().putLong(UNTIL, level.getGameTime() + ShenronShadowRules.END_TICK + 20);
        return true;
    }

    public static boolean ownsActive(ShenronBossEntity owner, ShenronGiantShadowEntity shadow) {
        CompoundTag data = owner.getPersistentData();
        return data.hasUUID(ACTIVE) && data.getUUID(ACTIVE).equals(shadow.getUUID());
    }

    public static void release(ShenronBossEntity owner, ShenronGiantShadowEntity shadow) {
        if (!ownsActive(owner, shadow)) return;
        owner.getPersistentData().remove(ACTIVE);
        owner.getPersistentData().remove(UNTIL);
    }
}
