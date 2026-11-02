package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import java.util.List;
import java.util.UUID;

/** Server-side Phase 4 link: the temporary LindverEntity is Lindver's attack body. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronPhase4Controller {
    public static final String OWNER_TAG = "ShenronVoidPhase4Owner";
    public static final double HALF_AURA_WIDTH = 32.0D;

    private ShenronPhase4Controller() {}

    public static ShenronBossEntity findOwner(LindverEntity lindver) {
        if (!(lindver.level() instanceof ServerLevel level)
                || !lindver.getPersistentData().hasUUID(OWNER_TAG)) return null;
        UUID id = lindver.getPersistentData().getUUID(OWNER_TAG);
        Entity entity = level.getEntity(id);
        if (!(entity instanceof ShenronBossEntity boss) || !boss.isPhase4()
                || !lindver.getUUID().equals(boss.getPhaseFourLindverUUID())) return null;
        return boss;
    }

    private static boolean isInAura(ShenronBossEntity owner, LivingEntity target) {
        return owner != target && owner.isPhase4()
                && Math.abs(target.getX() - owner.getX()) <= HALF_AURA_WIDTH
                && Math.abs(target.getZ() - owner.getZ()) <= HALF_AURA_WIDTH;
    }

    /** Remove current benefits, including on entities that entered this tick. */
    public static void stripBeneficialEffects(ServerLevel level, ShenronBossEntity owner) {
        if (!owner.isPhase4()) return;
        AABB area = new AABB(owner.getX() - HALF_AURA_WIDTH, level.getMinBuildHeight(),
                owner.getZ() - HALF_AURA_WIDTH, owner.getX() + HALF_AURA_WIDTH,
                level.getMaxBuildHeight(), owner.getZ() + HALF_AURA_WIDTH);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                e -> e.isAlive() && isInAura(owner, e))) {
            for (MobEffectInstance effect : List.copyOf(victim.getActiveEffects())) {
                if (effect.getEffect().value().getCategory() == MobEffectCategory.BENEFICIAL) {
                    victim.removeEffect(effect.getEffect());
                }
            }
        }
    }

    /** Event is applied before a new potion/status buff can take effect. */
    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level)
                || event.getEffectInstance().getEffect().value().getCategory()
                != MobEffectCategory.BENEFICIAL) return;
        AABB possibleOwners = target.getBoundingBox().inflate(HALF_AURA_WIDTH + 2.0D,
                level.getMaxBuildHeight(), HALF_AURA_WIDTH + 2.0D);
        if (!level.getEntitiesOfClass(ShenronBossEntity.class, possibleOwners,
                boss -> isInAura(boss, target)).isEmpty()) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    /** Real death (including /kill) advances Phase 5; unloading does not. */
    @SubscribeEvent
    public static void onLindverDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)) return;
        ShenronBossEntity owner = findOwner(lindver);
        if (owner != null) owner.onLindverKilled(lindver.getUUID());
    }

    @SubscribeEvent
    public static void onLindverRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || lindver.getRemovalReason() != Entity.RemovalReason.KILLED) return;
        ShenronBossEntity owner = findOwner(lindver);
        if (owner != null) owner.onLindverKilled(lindver.getUUID());
    }
}
