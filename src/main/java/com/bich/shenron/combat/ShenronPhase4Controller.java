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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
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
    private static final String SHIELD_PRESENT_TAG = "ShenronVoidPhase4ShieldPresent";
    public static final String OWNER_POS_TAG = "ShenronVoidPhase4OwnerPos";
    public static final double HALF_AURA_WIDTH = 32.0D;

    private ShenronPhase4Controller() {}

    private static boolean validOwner(LindverEntity body, ShenronBossEntity owner, UUID id) {
        return owner != null && owner.level() == body.level() && owner.isAlive() && owner.isPhase4()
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

    /** A short owner-loading gap does not turn an active aerial cast into a shield break. */
    public static boolean hasLinkedShield(LindverEntity body) {
        ShenronBossEntity owner = findOwner(body);
        return owner != null ? owner.hasShield()
                : body.getPersistentData().getBoolean(SHIELD_PRESENT_TAG);
    }

    /** This is a data mirror only: it must never write targeting, navigation or poses. */
    public static void syncHealth(ShenronBossEntity owner, LindverEntity body) {
        if (!owner.isPhase4() || !owner.isAlive() || !body.isAlive()
                || !body.getUUID().equals(owner.getPhaseFourLindverUUID())
                || !body.getPersistentData().hasUUID(OWNER_TAG)
                || !owner.getUUID().equals(body.getPersistentData().getUUID(OWNER_TAG))) return;
        var data = body.getPersistentData();
        data.putBoolean(SHIELD_PRESENT_TAG, owner.hasShield());
        long at = owner.blockPosition().asLong();
        if (!data.contains(OWNER_POS_TAG) || data.getLong(OWNER_POS_TAG) != at)
            data.putLong(OWNER_POS_TAG, at);
        var max = body.getAttribute(Attributes.MAX_HEALTH);
        if (max != null && max.getBaseValue() != owner.getMaxHealth())
            max.setBaseValue(owner.getMaxHealth());
        float health = LindverPhaseFourRules.mirroredHealth(owner.getHealth(), body.getMaxHealth());
        if (body.getHealth() != health) body.setHealth(health);
    }

    /** Normalize a loaded linked body once, without resetting its combat memory. */
    @SubscribeEvent
    public static void onBodyJoined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel
                && event.getEntity() instanceof LindverEntity body
                && body.getPersistentData().hasUUID(OWNER_TAG))
            LindverCombatController.configureLinked(body);
    }

    /**
     * Owner loading must NEVER cancel EntityTickEvent.Pre. Native entity ticking
     * advances materialization, locomotion and the Post combat/skill controllers.
     * Damage is fail-closed separately while an authoritative owner is unavailable.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeBodyTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LindverEntity body)
                || !(body.level() instanceof ServerLevel level)
                || !body.isAlive() || !body.getPersistentData().hasUUID(OWNER_TAG)) return;
        var data = body.getPersistentData();
        ShenronBossEntity owner = findOwner(body);
        Entity candidate = owner != null ? owner : level.getEntity(data.getUUID(OWNER_TAG));
        if (owner == null && candidate instanceof ShenronBossEntity boss
                && boss.bindPhaseFourBody(body)) owner = findOwner(body);
        int missing = owner == null ? Math.min(1000000,
                data.getInt(LindverCombatController.OWNER_MISSING_TICKS_TAG) + 1) : 0;
        BlockPos at = data.contains(OWNER_POS_TAG)
                ? BlockPos.of(data.getLong(OWNER_POS_TAG)) : body.blockPosition();
        boolean regionLoaded = level.areEntitiesLoaded(new ChunkPos(at).toLong());
        boolean confirmedInvalid = candidate != null && (!(candidate instanceof ShenronBossEntity boss)
                || !boss.isAlive() || !boss.isPhase4()
                || (boss.getPhaseFourLindver() != null
                    && boss.getPhaseFourLindver() != body));
        var action = LindverPhaseFourRules.linkAction(owner != null || confirmedInvalid, owner != null,
                regionLoaded, missing);
        if (action == LindverPhaseFourRules.LinkAction.RUN_SHARED_AI) {
            data.remove(LindverCombatController.OWNER_MISSING_TICKS_TAG);
            syncHealth(owner, body);
            return;
        }
        data.putInt(LindverCombatController.OWNER_MISSING_TICKS_TAG, missing);
        if (action == LindverPhaseFourRules.LinkAction.RETIRE) {
            LindverCombatController.suspendLinkedBody(level, body);
            body.discard();
            event.setCanceled(true); // Only a permanently retired body stops ticking.
            return;
        }
        // Keep the same native brain/animation running during asynchronous loading.
        // No target/path/pose/cooldown writes are allowed on this branch.
        if (missing % 20 == 1)
            level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(at), 2, at);
    }

    /** Bounded ground search; never materialize inside blocks or over the void. */
    public static Vec3 findGround(ServerLevel level, LindverEntity body, Vec3 center) {
        for (int radius = 0; radius <= 8; radius += 2) {
            int samples = radius == 0 ? 1 : 8;
            for (int i = 0; i < samples; i++) {
                double angle = i * Math.PI / 4.0D;
                double x = center.x + Math.cos(angle) * radius;
                double z = center.z + Math.sin(angle) * radius;
                for (int dy = 3; dy >= -24; dy--) {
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

    /** Real death (including /kill) advances Phase 5; unloading does not. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLindverDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof LindverEntity lindver)) return;
        ShenronBossEntity owner = findOwner(lindver);
        if (owner != null) owner.onLindverKilled(lindver.getUUID());
    }

    @SubscribeEvent
    public static void onLindverRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)) return;
        ShenronBossEntity owner = findOwner(lindver);
        if (owner == null) return;
        owner.trackPhaseFourBody(lindver);
        if (lindver.getRemovalReason() == Entity.RemovalReason.KILLED)
            owner.onLindverKilled(lindver.getUUID());
        else if (lindver.getRemovalReason() == Entity.RemovalReason.DISCARDED)
            owner.onPhaseFourBodyDiscarded(lindver.getUUID());
    }
}
