package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

import java.util.List;
import java.util.UUID;

/** Encounter bookkeeping only. Lindver owns its complete combat lifecycle. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronPhase4Controller {
    public static final String OWNER_TAG = "ShenronVoidPhase4Owner";
    public static final String OWNER_POS_TAG = "ShenronVoidPhase4OwnerPos";
    public static final double HALF_AURA_WIDTH = 32.0D;

    private ShenronPhase4Controller() {}

    private static boolean validOwner(LindverEntity body, ShenronBossEntity owner, UUID id) {
        return owner != null && owner.level() == body.level() && owner.isAlive() && (owner.isPhase4() || com.bich.shenron.command.ForceSkillTest.active(owner))
                && id.equals(owner.getUUID()) && body.getUUID().equals(owner.getPhaseFourLindverUUID());
    }

    /** Pure validation: never cancel a skill or mutate the reciprocal slot here. */
    public static ShenronBossEntity findOwner(LindverEntity body) {
        if (!(body.level() instanceof ServerLevel level)
                || !body.getPersistentData().hasUUID(OWNER_TAG)) return null;
        UUID id = body.getPersistentData().getUUID(OWNER_TAG);
        ShenronBossEntity cached = body.getPhaseFourOwnerHandle();
        if (validOwner(body, cached, id)) return cached;
        body.setPhaseFourOwnerHandle(null);
        Entity found = level.getEntity(id);
        if (!(found instanceof ShenronBossEntity owner) || !validOwner(body, owner, id)) return null;
        body.setPhaseFourOwnerHandle(owner);
        return owner;
    }

    /** One-time legacy migration; ordinary loads preserve HP, shield and cooldowns. */
    @SubscribeEvent
    public static void onBodyJoined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel
                && event.getEntity() instanceof LindverEntity body
                && body.getPersistentData().hasUUID(OWNER_TAG)) {
            LindverCombatController.configurePhaseFourBoss(body);
        }
    }

    /** No Pre cancellation, AI gate, HP mirror, target or movement writes. */
    @SubscribeEvent
    public static void afterBodyTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity body)
                || !(body.level() instanceof ServerLevel level)
                || !body.getPersistentData().hasUUID(OWNER_TAG)) return;
        // Post observes the outcome after all cancellable death handlers have returned.
        if (body.isDeadOrDying() && body.deathTime > 0) {
            recordDeath(level, body);
            return;
        }
        if (!body.isAlive()) return;
        ShenronBossEntity owner = findOwner(body);
        if (owner == null && level.getEntity(body.getPersistentData().getUUID(OWNER_TAG))
                instanceof ShenronBossEntity boss) {
            if (!boss.bindPhaseFourBody(body)) {
                // The owner is present but no longer in Phase 4, or now owns
                // another body. This is a stale avatar, never a second boss.
                LindverCombatController.suspendLinkedBody(level, body);
                body.discard();
                return;
            }
            owner = findOwner(body);
        }
        if (owner != null) {
            body.getPersistentData().remove(LindverCombatController.OWNER_MISSING_TICKS_TAG);
            owner.trackPhaseFourBody(body);
            body.getPersistentData().putLong(OWNER_POS_TAG, owner.blockPosition().asLong());
        } else {
            int missing = Math.min(600, Math.max(0,
                    body.getPersistentData().getInt(LindverCombatController.OWNER_MISSING_TICKS_TAG)) + 1);
            body.getPersistentData().putInt(LindverCombatController.OWNER_MISSING_TICKS_TAG, missing);
            if (LindverPhaseFourRules.orphanExpired(missing)) {
                // The death path is forbidden: the original may still be alive
                // in an unloaded chunk and must recover by making a new avatar.
                PhaseFourEncounterData.get(level).recordDiscard(body.getUUID(),
                        body.getPersistentData().getUUID(OWNER_TAG));
                LindverCombatController.suspendLinkedBody(level, body);
                body.discard();
                return;
            }
            if (level.getGameTime() % 20 != 0 || !body.getPersistentData().contains(OWNER_POS_TAG))
                return;
            BlockPos at = BlockPos.of(body.getPersistentData().getLong(OWNER_POS_TAG));
            ServerWorldTasks.enqueue(level, () -> {
                if (!body.isRemoved() && body.isAlive() && body.level() == level
                        && findOwner(body) == null)
                    level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(at), 2, at);
            });
        }
    }

    private static void recordDeath(ServerLevel level, LindverEntity body) {
        UUID ownerId = body.getPersistentData().getUUID(OWNER_TAG);
        PhaseFourEncounterData.get(level).recordDeath(body.getUUID(), ownerId);
        ShenronBossEntity owner = findOwner(body);
        if (owner != null) owner.onLindverKilled(body.getUUID());
    }

    /** Bounded ground search; never materialize inside blocks or over the void. */
    public static Vec3 findGround(ServerLevel level, LindverEntity body, Vec3 center) {
        // Phase 3 may die while hovering high above a cliff. Search downward
        // before declaring the materialization site unusable; only loaded,
        // collision-safe ground is accepted (no teleport through blocks).
        for (int radius = 0; radius <= 16; radius += 2) {
            int samples = radius == 0 ? 1 : 8;
            for (int i = 0; i < samples; i++) {
                double angle = i * Math.PI / 4.0D;
                double x = center.x + Math.cos(angle) * radius;
                double z = center.z + Math.sin(angle) * radius;
                for (int dy = 3; dy >= -48; dy--) {
                    Vec3 feet = new Vec3(x, Math.floor(center.y) + dy, z);
                    if (LindverTacticalAI.canStandAt(level, body, feet)) return feet;
                }
            }
        }
        return null;
    }

    private static boolean isInAura(ShenronBossEntity owner, LivingEntity target) {
        return owner != target && !(target instanceof LindverEntity)
                && !owner.isAlliedTo(target) && owner.isAlive() && owner.isPhase4()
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

    /** Unload/discard is never interpreted as victory. */
    @SubscribeEvent
    public static void onLindverRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof LindverEntity body)
                || !(event.getLevel() instanceof ServerLevel level)
                || !body.getPersistentData().hasUUID(OWNER_TAG)) return;
        boolean killed = body.getRemovalReason() == Entity.RemovalReason.KILLED && body.isDeadOrDying();
        boolean discarded = body.getRemovalReason() == Entity.RemovalReason.DISCARDED
                || (body.getRemovalReason() == Entity.RemovalReason.KILLED && !body.isDeadOrDying());
        // Removal may run inside DistanceManager's chunk-holder iteration.
        // Owner tracking moves an entity, and victory changes phase/world state.
        ServerWorldTasks.enqueue(level, () -> {
            if (killed) recordDeath(level, body);
            else if (discarded) {
                UUID ownerId = body.getPersistentData().getUUID(OWNER_TAG);
                PhaseFourEncounterData.get(level).recordDiscard(body.getUUID(), ownerId);
                if (level.getEntity(ownerId) instanceof ShenronBossEntity owner)
                    owner.onPhaseFourBodyDiscarded(body.getUUID());
            }
        });
    }
}
