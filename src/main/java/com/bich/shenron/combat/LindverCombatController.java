package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import com.mojang.brigadier.Command;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.HashMap;
import java.util.Locale;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lindver combat foundation. Dedicated Lindver entities and older
 * deliberately tagged Wardens use these rules. Vanilla Wardens stay vanilla.
 *
 * Linked avatar: the Shenron owner is the only HP/shield authority.
 * Command avatar: independent 1000 HP, no shield, its own HP boss bar.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverCombatController {
    public static final String SOLO_TAG = "ShenronVoidLindverStandalone";
    private static final String LAST_ATTACKER_TAG = "ShenronVoidLindverLastAttacker";
    private static final String LAST_DAMAGE_TICK_TAG = "ShenronVoidLindverLastDamageTick";
    private static final String TARGET_CHARGE_TAG = "ShenronVoidLindverTargetCharge";
    private static final String SPEAR_CHARGE_TAG = "ShenronVoidLindverSpearCharge";
    private static final String ATTACK_MODE_TAG = "ShenronVoidLindverAttackMode";
    private static final String ATTACK_TIME_TAG = "ShenronVoidLindverAttackTime";
    private static final String ATTACK_VICTIM_TAG = "ShenronVoidLindverAttackVictim";
    private static final String ATTACK_FACING_TAG = "ShenronVoidLindverAttackFacing";
    private static final String ATTACK_HIT_RAGE_TAG = "ShenronVoidLindverAttackHitRage";
    private static final String ATTACK_SEQUENCE_TAG = "ShenronVoidLindverAttackSequence";
    private static final double TARGET_PERIOD_TICKS = 10.0D;
    private static final double ATTACK_RECOVERY_TICKS = 30.0D;
    private static final double NORMAL_HIT_TICK = 7.0D;
    private static final double NORMAL_FINISH_TICK = 11.0D;
    private static final double COMBO_FINISH_TICK = 56.0D;
    private static final double[] COMBO_HIT_TICKS = {7, 18, 29, 40, 51};
    private static final double[] COMBO_BASE_DAMAGE = {20, 10, 24, 18, 50};
    private static final double[] COMBO_MAX_HP_RATIO = {0.02, 0.01, 0.04, 0.03, 0.08};
    private static final int ATTACK_NORMAL = 1;
    private static final int ATTACK_COMBO = 2;
    private static final int DAMAGE_INTERVAL_TICKS = 40;
    private static final float MAX_DAMAGE_PER_HIT = 100.0F;
    private static final float SOLO_HEALTH = 1000.0F;
    private static final double SPEAR_REACH = 5.0D;
    private static final double HALF_AURA = 32.0D;
    private static final ThreadLocal<UUID> ATTACKER_IN_PROGRESS = new ThreadLocal<>();
    private static final Map<UUID, ServerBossEvent> SOLO_BARS = new HashMap<>();
    private static final Map<UUID, Set<UUID>> SOLO_VIEWERS = new HashMap<>();

    private LindverCombatController() {}

    public static boolean isStandalone(Warden warden) {
        return warden.getPersistentData().getBoolean(SOLO_TAG)
                || warden instanceof LindverEntity
                && !warden.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG);
    }

    public static boolean isLindver(Warden warden) {
        return warden instanceof LindverEntity || isStandalone(warden)
                || warden.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG);
    }

    /** Called from Shenron's Phase 4 spawn path, never for arbitrary Wardens. */
    public static void configureLinked(Warden warden) {
        warden.getPersistentData().remove(SOLO_TAG);
        configureAppearance(warden);
    }

    public static void configureStandalone(Warden warden) {
        configureAppearance(warden);
        warden.getPersistentData().putBoolean(SOLO_TAG, true);
        AttributeInstance maxHealth = warden.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(SOLO_HEALTH);
        warden.setHealth(SOLO_HEALTH);
    }

    private static void configureAppearance(Warden warden) {
        warden.setCustomName(Component.literal("Lindver"));
        warden.setCustomNameVisible(true);
        warden.setPersistenceRequired();
        AttributeInstance scale = warden.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(1.2D);
        // Gameplay spear item; GeckoLib renders Lindver's own polearm mesh.
        warden.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
    }

    /** Operator-only creation; ordinary vanilla Warden summoning is unchanged. */
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("shenronvoid")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("lindver").executes(context -> {
                    ServerLevel level = context.getSource().getLevel();
                    Warden warden = ModEntities.LINDVER.get().create(level);
                    if (warden == null) return 0;
                    Vec3 at = context.getSource().getPosition();
                    warden.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
                    configureStandalone(warden);
                    if (!level.addFreshEntity(warden)) return 0;
                    context.getSource().sendSuccess(
                            () -> Component.literal("Đã triệu hồi Lindver độc lập (1000 HP)."),
                            true);
                    return Command.SINGLE_SUCCESS;
                })));
    }

    /**
     * Incoming damage is the single gate for both Lindver forms:
     * at most one successful hit / 40 ticks, at most 100 damage, 10% parry.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Warden warden)
                || !isLindver(warden) || warden.level().isClientSide
                || event.isCanceled() || event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        float incoming = event.getAmount();
        if (!Float.isFinite(incoming) || incoming <= 0.0F) {
            event.setCanceled(true);
            return;
        }
        if (isReflectedDamage(warden, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        CompoundTag data = warden.getPersistentData();
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof LivingEntity && attacker != warden) {
            data.putUUID(LAST_ATTACKER_TAG, attacker.getUUID());
        }
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(warden);
        if (owner != null && ShenronDamageRules.isImmuneDamage(event.getSource())) {
            event.setCanceled(true);
            return;
        }
        long now = warden.level().getGameTime();
        if (data.contains(LAST_DAMAGE_TICK_TAG)
                && now - data.getLong(LAST_DAMAGE_TICK_TAG) < DAMAGE_INTERVAL_TICKS) {
            event.setCanceled(true);
            return;
        }
        if ((attacker != null || event.getSource().getDirectEntity() != null)
                && warden.getRandom().nextFloat() < 0.10F) {
            if (warden instanceof LindverEntity lindver) lindver.animateWingParry();
            if (warden.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT,
                        warden.getX(), warden.getY() + warden.getBbHeight() * 0.65D,
                        warden.getZ(), 18, 0.95D, 0.8D, 0.95D, 0.08D);
                level.playSound(null, warden.getX(), warden.getY(), warden.getZ(),
                        SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.15F, 1.3F);
            }
            event.setCanceled(true);
            return;
        }
        data.putLong(LAST_DAMAGE_TICK_TAG, now);
        event.setAmount(Math.min(incoming, MAX_DAMAGE_PER_HIT));
    }

    /** Detect synchronous reflection (including modded reflect damage) and thorns. */
    private static boolean isReflectedDamage(Warden warden, DamageSource source) {
        if (ShenronDamageRules.isSelfInflicted(source, warden)
                || source.is(DamageTypes.THORNS)
                || warden.getUUID().equals(ATTACKER_IN_PROGRESS.get())) return true;
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(warden);
        if (owner != null && ShenronDamageRules.isSelfInflicted(source, owner))
            return true;
        ResourceLocation key = source.typeHolder().unwrapKey()
                .map(value -> value.location()).orElse(null);
        if (key == null) return false;
        String path = key.getPath().toLowerCase(Locale.ROOT);
        return path.contains("reflect") || path.contains("thorns")
                || path.contains("rebound") || path.contains("retaliat");
    }

    /** Extra guarantee that later damage modifiers cannot exceed the cap. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStandaloneDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof Warden warden)
                || !isLindver(warden) || event.getSource().is(DamageTypes.GENERIC_KILL))
            return;
        event.setNewDamage(Mth.clamp(event.getNewDamage(), 0.0F, MAX_DAMAGE_PER_HIT));
    }

    @SubscribeEvent
    public static void onEffects(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof Warden warden
                && ShenronPhase4Controller.findOwner(warden) != null
                && event.getEffectInstance().getEffect().value().getCategory()
                == MobEffectCategory.HARMFUL) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Warden warden)
                || !(warden.level() instanceof ServerLevel level) || !isLindver(warden)
                || !warden.isAlive()) return;
        // /summon shenronvoid:lindver also creates a standalone boss,
        // even without the dedicated /shenronvoid lindver command.
        if (warden instanceof LindverEntity
                && !warden.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                && !warden.getPersistentData().getBoolean(SOLO_TAG)) {
            configureStandalone(warden);
        }
        // One action clock per Lindver. Every 1% HP missing advances
        // these clocks 1% faster; the dimension still runs at 20 TPS.
        double speed = warden instanceof LindverEntity lindver
                ? lindver.getAccelerationMultiplier() : 1.0D;
        CompoundTag clock = warden.getPersistentData();
        double focus = Math.min(TARGET_PERIOD_TICKS,
                clock.getDouble(TARGET_CHARGE_TAG) + speed);
        // Never chase or reselect mid-combo: a target may dodge the locked strikes.
        if (focus >= TARGET_PERIOD_TICKS && clock.getInt(ATTACK_MODE_TAG) == 0) {
            LivingEntity target = findTarget(level, warden);
            if (target != null) {
                warden.increaseAngerAt(target, 80, false);
                warden.setTarget(target);
                tryBlinkToTarget(level, warden, target);
            }
            focus -= TARGET_PERIOD_TICKS;
        }
        clock.putDouble(TARGET_CHARGE_TAG, focus);
        tickSpearAttack(level, warden, warden.getTarget(), speed);
        if ((warden.tickCount % 20) == 0) {
            applyWeakeningAura(level, warden);
            ShenronBossEntity owner = ShenronPhase4Controller.findOwner(warden);
            if (owner != null) {
                // Copy the summoner's combat passives, not its activated skills.
                inheritAttribute(warden, owner, Attributes.ARMOR, 30.0D);
                inheritAttribute(warden, owner, Attributes.KNOCKBACK_RESISTANCE, 1.0D);
                inheritAttribute(warden, owner, Attributes.MOVEMENT_SPEED, 1.0D);
                AttributeInstance attack = warden.getAttribute(Attributes.ATTACK_DAMAGE);
                if (attack != null) {
                    double inherited = Math.max(30.0D,
                            owner.getAttributeValue(Attributes.ATTACK_DAMAGE))
                                    * owner.getAttackGrowthMultiplier();
                    attack.setBaseValue(Math.min(2048.0D, inherited));
                }
                // The owner already owns shield and the HP-based damage reduction.
                for (MobEffectInstance effect : java.util.List.copyOf(warden.getActiveEffects())) {
                    if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
                        warden.removeEffect(effect.getEffect());
                }
            }
        }
        if (isStandalone(warden)) updateSoloBossBar(level, warden);
    }

    private static void inheritAttribute(Warden avatar, ShenronBossEntity owner,
                                         net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> type,
                                         double maximum) {
        AttributeInstance attribute = avatar.getAttribute(type);
        if (attribute != null) {
            attribute.setBaseValue(Mth.clamp(owner.getAttributeValue(type), 0.0D, maximum));
        }
    }

    private static LivingEntity findTarget(ServerLevel level, Warden warden) {
        CompoundTag data = warden.getPersistentData();
        if (data.hasUUID(LAST_ATTACKER_TAG)) {
            UUID id = data.getUUID(LAST_ATTACKER_TAG);
            ServerPlayer online = level.getServer().getPlayerList().getPlayer(id);
            Entity found = online != null ? online : level.getEntity(id);
            if (found instanceof LivingEntity candidate && candidate.isAlive()
                    && candidate.level() == level
                    && !warden.isAlliedTo(candidate)
                    && !(candidate instanceof Player p && (p.isCreative() || p.isSpectator())))
                return candidate;
            if (found != null && !found.isAlive()) data.remove(LAST_ATTACKER_TAG);
        }
        return level.getEntitiesOfClass(ServerPlayer.class,
                warden.getBoundingBox().inflate(128.0D),
                p -> p.isAlive() && !p.isCreative() && !p.isSpectator()
                        && !warden.isAlliedTo(p)).stream()
                .min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(warden)))
                .orElse(null);
    }

    private static void tryBlinkToTarget(ServerLevel level, Warden warden, LivingEntity target) {
        double distanceSq = warden.distanceToSqr(target);
        if (distanceSq < 7.0D * 7.0D) return;
        int blinks = distanceSq > 36.0D * 36.0D ? 3 : 1;
        boolean rageAwarded = false;
        for (int blink = 0; blink < blinks; blink++) {
            for (int attempt = 0; attempt < 8; attempt++) {
                double angle = warden.getRandom().nextDouble() * Math.PI * 2.0D;
                double radius = 2.8D + warden.getRandom().nextDouble() * 1.8D;
                double x = target.getX() + Math.cos(angle) * radius;
                double y = target.getY();
                double z = target.getZ() + Math.sin(angle) * radius;
                Vec3 offset = new Vec3(x - warden.getX(), y - warden.getY(), z - warden.getZ());
                if (!level.noCollision(warden, warden.getBoundingBox().move(offset))) continue;
                if (!rageAwarded) {
                    LindverRageSystem.onSkillCast(warden);
                    rageAwarded = true;
                }
                level.sendParticles(ParticleTypes.PORTAL, warden.getX(),
                        warden.getY() + 1.0D, warden.getZ(),
                        24, 0.5D, 1.0D, 0.5D, 0.08D);
                warden.teleportTo(x, y, z);
                level.sendParticles(ParticleTypes.PORTAL, x, y + 1.0D, z,
                        28, 0.5D, 1.0D, 0.5D, 0.1D);
                break;
            }
        }
    }

    /**
     * Two server-authoritative, NON-HOMING attack sequences.
     * Single: teleport beside the victim, slash once for 24 + 2% target Max HP.
     * Combo: five timed slashes (20+2%, 10+1%, 24+4%, 18+3%, 50+8%).
     * Each swing has a fixed facing arc and a 5-block entity reach.
     * Target is locked at cast time and can evade later swings.
     *
     * One cast = +2 Rage; its first confirmed hit adds +6 (8 total).
     * Every confirmed hit separately contributes to Death Mark.
     */
    private static void tickSpearAttack(ServerLevel level, Warden warden,
                                        LivingEntity target, double speed) {
        CompoundTag data = warden.getPersistentData();
        int mode = data.getInt(ATTACK_MODE_TAG);
        if (mode != 0) {
            advanceAttack(level, warden, data, mode, speed);
            return;
        }

        double recovery = Math.min(ATTACK_RECOVERY_TICKS,
                data.getDouble(SPEAR_CHARGE_TAG) + speed);
        data.putDouble(SPEAR_CHARGE_TAG, recovery);
        if (recovery < ATTACK_RECOVERY_TICKS || !canStartAttack(level, warden, target))
            return;

        int sequence = data.getInt(ATTACK_SEQUENCE_TAG);
        boolean combo = sequence % 3 == 2
                && warden.distanceToSqr(target) <= SPEAR_REACH * SPEAR_REACH;
        if (!combo && !blinkForSingleSlash(level, warden, target)
                && warden.distanceToSqr(target) > SPEAR_REACH * SPEAR_REACH)
            return;

        // A combo never teleports between hits. The basic slash only teleports
        // BEFORE its windup, then similarly commits to a fixed attack direction.
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, combo ? ATTACK_COMBO : ATTACK_NORMAL);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG, faceTarget(warden, target));
        data.putBoolean(ATTACK_HIT_RAGE_TAG, false);
        data.putInt(ATTACK_SEQUENCE_TAG, sequence + 1);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        warden.getNavigation().stop();
        if (warden instanceof LindverEntity lindver) lindver.animateSpearStrike();
        LindverRageSystem.onSkillCast(warden);
    }

    private static boolean canStartAttack(ServerLevel level, Warden warden,
                                          LivingEntity target) {
        return target != null && target != warden && target.isAlive()
                && target.level() == level && !warden.isAlliedTo(target)
                && warden.distanceToSqr(target) <= 16.0D * 16.0D
                && !(target instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    /** Single attack teleport: prefer a safe position behind the victim. */
    private static boolean blinkForSingleSlash(ServerLevel level, Warden warden,
                                               LivingEntity target) {
        double originalX = warden.getX();
        double originalY = warden.getY();
        double originalZ = warden.getZ();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = attempt == 0
                    ? Math.atan2(-target.getLookAngle().z, -target.getLookAngle().x)
                    : warden.getRandom().nextDouble() * Math.PI * 2.0D;
            double radius = 2.5D + warden.getRandom().nextDouble() * 0.8D;
            double x = target.getX() + Math.cos(angle) * radius;
            double y = target.getY();
            double z = target.getZ() + Math.sin(angle) * radius;
            Vec3 shift = new Vec3(x - originalX, y - originalY, z - originalZ);
            if (!level.noCollision(warden, warden.getBoundingBox().move(shift))) continue;
            level.sendParticles(ParticleTypes.PORTAL, originalX,
                    originalY + 1.1D, originalZ,
                    20, 0.45D, 0.7D, 0.45D, 0.07D);
            warden.teleportTo(x, y, z);
            level.sendParticles(ParticleTypes.PORTAL, x, y + 1.1D, z,
                    26, 0.4D, 0.8D, 0.4D, 0.09D);
            level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.HOSTILE, 0.85F, 1.2F);
            return true;
        }
        return false;
    }

    private static float faceTarget(Warden warden, LivingEntity target) {
        float yaw = (float) Math.toDegrees(Math.atan2(
                -(target.getX() - warden.getX()), target.getZ() - warden.getZ()));
        warden.setYRot(yaw);
        warden.setYHeadRot(yaw);
        warden.setYBodyRot(yaw);
        return yaw;
    }

    private static void advanceAttack(ServerLevel level, Warden warden,
                                      CompoundTag data, int mode, double speed) {
        LivingEntity target = null;
        if (data.hasUUID(ATTACK_VICTIM_TAG)) {
            Entity found = level.getEntity(data.getUUID(ATTACK_VICTIM_TAG));
            if (found instanceof LivingEntity living) target = living;
        }
        if (target == null || !target.isAlive() || !target.level().equals(level)) {
            finishAttack(data);
            return;
        }

        // The Warden brain must not walk/teleport into the victim mid-swing.
        warden.getNavigation().stop();
        float lockedYaw = data.getFloat(ATTACK_FACING_TAG);
        warden.setYRot(lockedYaw);
        warden.setYBodyRot(lockedYaw);
        warden.setYHeadRot(lockedYaw);
        Vec3 velocity = warden.getDeltaMovement();
        warden.setDeltaMovement(0.0D, velocity.y, 0.0D);
        double previous = data.getDouble(ATTACK_TIME_TAG);
        double elapsed = previous + Math.max(1.0D, Math.min(1.99D, speed));
        data.putDouble(ATTACK_TIME_TAG, elapsed);

        if (mode == ATTACK_NORMAL) {
            if (previous < NORMAL_HIT_TICK && elapsed >= NORMAL_HIT_TICK)
                applySlash(level, warden, data, target, 24.0D, 0.02D, 0, false);
            if (elapsed >= NORMAL_FINISH_TICK) finishAttack(data);
        } else if (mode == ATTACK_COMBO) {
            for (int stage = 0; stage < COMBO_HIT_TICKS.length; stage++) {
                double animationTick = stage * 11.0D;
                if (stage > 0 && previous < animationTick && elapsed >= animationTick
                        && warden instanceof LindverEntity lindver)
                    lindver.animateSpearStrike();
                if (previous < COMBO_HIT_TICKS[stage]
                        && elapsed >= COMBO_HIT_TICKS[stage])
                    applySlash(level, warden, data, target,
                            COMBO_BASE_DAMAGE[stage], COMBO_MAX_HP_RATIO[stage],
                            stage, true);
            }
            if (elapsed >= COMBO_FINISH_TICK) finishAttack(data);
        } else {
            finishAttack(data);
        }
    }

    /**
     * Collision is evaluated at the actual impact tick and only in the arc
     * recorded at cast time. No aiming correction or target teleport occurs.
     */
    private static void applySlash(ServerLevel level, Warden warden, CompoundTag data,
                                   LivingEntity target, double base, double hpRatio,
                                   int stage, boolean combo) {
        if (!target.isAlive() || !warden.hasLineOfSight(target)
                || warden.distanceToSqr(target) > SPEAR_REACH * SPEAR_REACH
                || warden.isAlliedTo(target)
                || target instanceof Player p && (p.isCreative() || p.isSpectator()))
            return;
        double dx = target.getX() - warden.getX();
        double dz = target.getZ() - warden.getZ();
        float direction = (float) Math.toDegrees(Math.atan2(-dx, dz));
        if (Math.abs(Mth.wrapDegrees(direction - data.getFloat(ATTACK_FACING_TAG))) > 75.0F)
            return;

        float damage = (float) Math.min(Float.MAX_VALUE,
                base + Math.max(0.0D, target.getMaxHealth()) * hpRatio);
        if (!Float.isFinite(damage) || damage <= 0.0F) return;

        // Minecraft's usual 10-tick hit i-frames must not silently swallow
        // the combo's 2nd..5th strikes, especially with the HP-speed passive.
        int oldInvulnerable = target.invulnerableTime;
        if (combo && stage > 0) target.invulnerableTime = 0;
        boolean landed;
        ATTACKER_IN_PROGRESS.set(warden.getUUID());
        try {
            landed = target.hurt(warden.damageSources().mobAttack(warden), damage);
        } finally {
            if (combo && stage > 0)
                target.invulnerableTime = Math.max(oldInvulnerable,
                        target.invulnerableTime);
            ATTACKER_IN_PROGRESS.remove();
        }
        if (!landed) return;

        if (!data.getBoolean(ATTACK_HIT_RAGE_TAG)) {
            LindverRageSystem.onSkillHit(warden);
            data.putBoolean(ATTACK_HIT_RAGE_TAG, true);
        }

        double midY = target.getY() + target.getBbHeight() * 0.55D;
        level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                target.getX(), midY, target.getZ(), combo ? 6 : 4,
                0.4D, 0.42D, 0.4D, 0.02D);
        level.sendParticles(ParticleTypes.CRIT,
                target.getX(), midY, target.getZ(), combo ? 13 : 8,
                0.3D, 0.35D, 0.3D, 0.11D);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE,
                combo ? 1.1F : 0.9F, 1.16F - stage * 0.07F);

        if (combo && stage == 3) {
            // Fourth strike: a light upward launch, not a hard knockback.
            Vec3 motion = target.getDeltaMovement();
            target.setDeltaMovement(motion.x * 0.6D,
                    Math.max(0.42D, motion.y), motion.z * 0.6D);
            target.hurtMarked = true;
            level.sendParticles(ParticleTypes.CLOUD,
                    target.getX(), target.getY() + 0.25D, target.getZ(),
                    16, 0.35D, 0.14D, 0.35D, 0.08D);
        } else if (combo && stage == 4) {
            // Fifth strike: drive the launched enemy back into the ground.
            Vec3 motion = target.getDeltaMovement();
            target.setDeltaMovement(motion.x * 0.3D,
                    Math.min(-0.85D, motion.y - 0.65D), motion.z * 0.3D);
            target.hurtMarked = true;
            level.sendParticles(ParticleTypes.EXPLOSION,
                    target.getX(), target.getY() + 0.2D, target.getZ(),
                    3, 0.4D, 0.12D, 0.4D, 0.02D);
            level.sendParticles(ParticleTypes.CLOUD,
                    target.getX(), target.getY() + 0.1D, target.getZ(),
                    32, 0.8D, 0.15D, 0.8D, 0.15D);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.7F, 1.55F);
        }
    }

    private static void finishAttack(CompoundTag data) {
        data.remove(ATTACK_MODE_TAG);
        data.remove(ATTACK_TIME_TAG);
        data.remove(ATTACK_VICTIM_TAG);
        data.remove(ATTACK_FACING_TAG);
        data.remove(ATTACK_HIT_RAGE_TAG);
        // Cooldown remains at zero until the next combat tick begins.
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
    }

    private static void applyWeakeningAura(ServerLevel level, Warden warden) {
        AABB area = new AABB(warden.getX() - HALF_AURA, level.getMinBuildHeight(),
                warden.getZ() - HALF_AURA, warden.getX() + HALF_AURA,
                level.getMaxBuildHeight(), warden.getZ() + HALF_AURA);
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(warden);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.isAlive() && entity != warden && entity != owner
                        && !warden.isAlliedTo(entity)
                        && !(entity instanceof Player player
                                && (player.isCreative() || player.isSpectator())))) {
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    45, 0, false, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN,
                    45, 0, false, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,
                    45, 0, false, false, true));
        }
    }

    private static void updateSoloBossBar(ServerLevel level, Warden warden) {
        UUID id = warden.getUUID();
        ServerBossEvent bar = SOLO_BARS.computeIfAbsent(id,
                ignored -> new ServerBossEvent(Component.literal("Lindver"),
                        BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS));
        bar.setProgress(Mth.clamp(warden.getHealth() / SOLO_HEALTH, 0.0F, 1.0F));
        Set<UUID> viewers = SOLO_VIEWERS.computeIfAbsent(id, ignored -> new HashSet<>());
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(warden) <= 96.0D * 96.0D) {
                if (viewers.add(player.getUUID())) bar.addPlayer(player);
            } else if (viewers.remove(player.getUUID())) {
                bar.removePlayer(player);
            }
        }
        for (UUID old : Set.copyOf(viewers)) {
            ServerPlayer online = level.getServer().getPlayerList().getPlayer(old);
            if (online == null || online.level() != level) {
                if (online != null) bar.removePlayer(online);
                viewers.remove(old);
            }
        }
    }

    @SubscribeEvent
    public static void onRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof Warden warden) || !isStandalone(warden)) return;
        UUID id = warden.getUUID();
        ServerBossEvent bar = SOLO_BARS.remove(id);
        SOLO_VIEWERS.remove(id);
        if (bar != null) bar.removeAllPlayers();
    }
}
