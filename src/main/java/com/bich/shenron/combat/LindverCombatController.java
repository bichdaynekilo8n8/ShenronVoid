package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.world.entity.player.Player;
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
 * Native Lindver-only combat foundation, with no vanilla boss AI.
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
    private static final String ATTACK_RECORDED_TAG = "ShenronVoidLindverAttackRecorded";
    private static final String LAST_ATTACK_MODE_TAG = "ShenronVoidLindverLastAttackMode";
    private static final String PREVIOUS_ATTACK_MODE_TAG = "ShenronVoidLindverPreviousAttackMode";
    private static final String RECOVERY_TARGET_TAG = "ShenronVoidLindverRecoveryTarget";
    private static final String AIR_AIM_X = "ShenronVoidLindverAirAimX";
    private static final String AIR_AIM_Y = "ShenronVoidLindverAirAimY";
    private static final String AIR_AIM_Z = "ShenronVoidLindverAirAimZ";
    private static final String DRAGON_AIM_X = "ShenronVoidLindverDragonAimX";
    private static final String DRAGON_AIM_Y = "ShenronVoidLindverDragonAimY";
    private static final String DRAGON_AIM_Z = "ShenronVoidLindverDragonAimZ";
    private static final double DRAGON_ANIMATION_START = 50.0D;
    private static final double DRAGON_CAST_FINISH = 61.0D;
    private static final int BASIC_ATTACK_WEIGHT = 1000;
    private static final double AIR_SLASH_HIT_TICK = 7.0D;
    private static final double TARGET_PERIOD_TICKS = 10.0D;
    private static final double NORMAL_HIT_TICK = 7.0D;
    private static final double NORMAL_FINISH_TICK = 11.0D;
    private static final double COMBO_FINISH_TICK = 56.0D;
    private static final double[] COMBO_HIT_TICKS = {7, 18, 29, 40, 51};
    private static final double[] COMBO_BASE_DAMAGE = {20, 10, 24, 18, 50};
    private static final double[] COMBO_MAX_HP_RATIO = {0.02, 0.01, 0.04, 0.03, 0.08};
    private static final int ATTACK_NORMAL = 1;
    private static final int ATTACK_COMBO = 2;
    private static final int ATTACK_AIR_SLASH = 3;
    private static final int ATTACK_DRAGON_VOLLEY = 4;
    private static final int ATTACK_SHADOW_CHAIN = 5;
    private static final int ATTACK_SWORD_STORM = 6;
    private static final int ATTACK_FALLING_SWORD = 7;
    private static final int ATTACK_DIVE_SLAM = 8;
    private static final int ATTACK_CLAW_FRENZY = 9;
    private static final int ATTACK_SHADOW_TRAP = 10;
    private static final int ATTACK_HOMING_BARRAGE = 11;
    private static final int ATTACK_IMPALE = 12;
    private static final int ATTACK_AERIAL_ASSAULT = 13;
    private static final int ATTACK_ULTIMATE_LASER = 14;
    private static final int ATTACK_POWER_BUFF = 15;
    private static final int DAMAGE_INTERVAL_TICKS = 40;
    private static final float MAX_DAMAGE_PER_HIT = 100.0F;
    private static final float SOLO_HEALTH = 1000.0F;
    private static final double SPEAR_REACH = 5.0D;
    private static final double HALF_AURA = 32.0D;
    private static final ThreadLocal<UUID> ATTACKER_IN_PROGRESS = new ThreadLocal<>();
    private static final Map<UUID, ServerBossEvent> SOLO_BARS = new HashMap<>();
    private static final Map<UUID, Set<UUID>> SOLO_VIEWERS = new HashMap<>();

    private LindverCombatController() {}

    public static boolean isStandalone(LindverEntity lindver) {
        return lindver.getPersistentData().getBoolean(SOLO_TAG)
                || !lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG);
    }

    public static boolean isLindver(LindverEntity lindver) {
        return lindver != null;
    }

    /** Called from Shenron's Phase 4 spawn path, never for arbitrary Lindvers. */
    public static void configureLinked(LindverEntity lindver) {
        lindver.getPersistentData().remove(SOLO_TAG);
        configureAppearance(lindver);
    }

    public static void configureStandalone(LindverEntity lindver) {
        configureAppearance(lindver);
        lindver.getPersistentData().putBoolean(SOLO_TAG, true);
        AttributeInstance maxHealth = lindver.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(SOLO_HEALTH);
        lindver.setHealth(SOLO_HEALTH);
    }

    private static void configureAppearance(LindverEntity lindver) {
        lindver.setCustomName(Component.literal("Lindver"));
        lindver.setCustomNameVisible(true);
        lindver.setPersistenceRequired();
        AttributeInstance scale = lindver.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(1.2D);
        // Its dedicated GeckoLib mesh already includes the physical polearm.
    }

    /** Operator-only creation; ordinary vanilla LindverEntity summoning is unchanged. */
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("shenronvoid")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("lindver").executes(context -> {
                    ServerLevel level = context.getSource().getLevel();
                    LindverEntity lindver = ModEntities.LINDVER.get().create(level);
                    if (lindver == null) return 0;
                    Vec3 at = context.getSource().getPosition();
                    lindver.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
                    configureStandalone(lindver);
                    if (!level.addFreshEntity(lindver)) return 0;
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
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !isLindver(lindver) || lindver.level().isClientSide
                || event.isCanceled()) return;
        if (lindver.isSummoning() && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            event.setCanceled(true);
            return;
        }
        if (LindverHomingBarrageSystem.isActive(lindver)) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        float incoming = event.getAmount();
        if (!Float.isFinite(incoming) || incoming <= 0.0F) {
            event.setCanceled(true);
            return;
        }
        if (isReflectedDamage(lindver, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        CompoundTag data = lindver.getPersistentData();
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof LivingEntity && attacker != lindver) {
            data.putUUID(LAST_ATTACKER_TAG, attacker.getUUID());
        }
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
        if (owner != null && ShenronDamageRules.isImmuneDamage(event.getSource())) {
            event.setCanceled(true);
            return;
        }
        long now = lindver.level().getGameTime();
        if (data.contains(LAST_DAMAGE_TICK_TAG)
                && now - data.getLong(LAST_DAMAGE_TICK_TAG) < DAMAGE_INTERVAL_TICKS) {
            event.setCanceled(true);
            return;
        }
        if ((attacker != null || event.getSource().getDirectEntity() != null)
                && lindver.getRandom().nextFloat() < 0.10F) {
            lindver.animateWingParry();
            if (lindver.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT,
                        lindver.getX(), lindver.getY() + lindver.getBbHeight() * 0.65D,
                        lindver.getZ(), 18, 0.95D, 0.8D, 0.95D, 0.08D);
                level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                        SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.15F, 1.3F);
            }
            event.setCanceled(true);
            return;
        }
        data.putLong(LAST_DAMAGE_TICK_TAG, now);
        event.setAmount(Math.min(incoming, MAX_DAMAGE_PER_HIT));
    }

    /** Detect synchronous reflection (including modded reflect damage) and thorns. */
    private static boolean isReflectedDamage(LindverEntity lindver, DamageSource source) {
        if (ShenronDamageRules.isSelfInflicted(source, lindver)
                || source.is(DamageTypes.THORNS)
                || lindver.getUUID().equals(ATTACKER_IN_PROGRESS.get())) return true;
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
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
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !isLindver(lindver) || event.getSource().is(DamageTypes.GENERIC_KILL))
            return;
        if (lindver.isSummoning()) {
            event.setNewDamage(0.0F);
            return;
        }
        if (LindverHomingBarrageSystem.isActive(lindver)) {
            event.setNewDamage(0.0F);
            return;
        }
        event.setNewDamage(Mth.clamp(event.getNewDamage(), 0.0F, MAX_DAMAGE_PER_HIT));
    }

    @SubscribeEvent
    public static void onEffects(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof LindverEntity lindver
                && ShenronPhase4Controller.findOwner(lindver) != null
                && event.getEffectInstance().getEffect().value().getCategory()
                == MobEffectCategory.HARMFUL) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level) || !isLindver(lindver)
                || !lindver.isAlive()) return;
        // /summon shenronvoid:lindver also creates a standalone boss,
        // even without the dedicated /shenronvoid lindver command.
        if (!lindver.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                && !lindver.getPersistentData().getBoolean(SOLO_TAG)) {
            configureStandalone(lindver);
        }
        // The linked avatar exists during the two-second materialization so
        // both models can cross-fade, but it cannot target, move or cast yet.
        if (lindver.isSummoning()) {
            lindver.getNavigation().stop();
            lindver.setTarget(null);
            lindver.setDeltaMovement(Vec3.ZERO);
            return;
        }
        // One action clock per Lindver. Every 1% HP missing advances
        // these clocks 1% faster; the dimension still runs at 20 TPS.
        double speed = lindver.getAccelerationMultiplier();
        CompoundTag clock = lindver.getPersistentData();
        double focus = Math.min(TARGET_PERIOD_TICKS,
                clock.getDouble(TARGET_CHARGE_TAG) + speed);
        // Never chase or reselect mid-combo: a target may dodge the locked strikes.
        if (focus >= TARGET_PERIOD_TICKS && clock.getInt(ATTACK_MODE_TAG) == 0) {
            LivingEntity target = findTarget(level, lindver);
            if (target != null) {
                lindver.setTarget(target);
            } else {
                lindver.setTarget(null);
            }
            focus -= TARGET_PERIOD_TICKS;
        }
        clock.putDouble(TARGET_CHARGE_TAG, focus);
        // During Dragon Volley charge, keep the grounded idle loop visible.
        // Only its final 10 ticks are owned by the spear-cast animation.
        int actionMode = clock.getInt(ATTACK_MODE_TAG);
        if (actionMode != 0
                && actionMode != ATTACK_SHADOW_CHAIN
                && actionMode != ATTACK_SWORD_STORM
                && actionMode != ATTACK_DIVE_SLAM
                && actionMode != ATTACK_CLAW_FRENZY
                && actionMode != ATTACK_SHADOW_TRAP
                && actionMode != ATTACK_HOMING_BARRAGE
                && actionMode != ATTACK_IMPALE
                && actionMode != ATTACK_AERIAL_ASSAULT
                && actionMode != ATTACK_ULTIMATE_LASER
                && (actionMode != ATTACK_DRAGON_VOLLEY
                        || clock.getDouble(ATTACK_TIME_TAG) >= DRAGON_ANIMATION_START)
                && (actionMode != ATTACK_FALLING_SWORD
                        || clock.getDouble(ATTACK_TIME_TAG)
                        >= LindverFallingSwordSystem.CHARGE_TICKS - 10.0D)
                && !lindver.isCombatAnimationActive()) {
            lindver.setCombatAnimationActive(true);
            lindver.animateSpearStrike();
        }
        // Ground movement is separate from committed attacks and temporary
        // Skill 5 hover. All skills compete by AI weight below.
        if (clock.getInt(ATTACK_MODE_TAG) == 0)
            LindverTacticalAI.pursue(level, lindver, lindver.getTarget());
        tickSpearAttack(level, lindver, lindver.getTarget(), speed);
        if ((lindver.tickCount % 20) == 0) {
            applyWeakeningAura(level, lindver);
            ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
            if (owner != null) {
                // Copy the summoner's combat passives, not its activated skills.
                inheritAttribute(lindver, owner, Attributes.ARMOR, 30.0D);
                inheritAttribute(lindver, owner, Attributes.KNOCKBACK_RESISTANCE, 1.0D);
                inheritAttribute(lindver, owner, Attributes.MOVEMENT_SPEED, 1.0D);
                AttributeInstance attack = lindver.getAttribute(Attributes.ATTACK_DAMAGE);
                if (attack != null) {
                    double inherited = Math.max(30.0D,
                            owner.getAttributeValue(Attributes.ATTACK_DAMAGE))
                                    * owner.getAttackGrowthMultiplier();
                    attack.setBaseValue(Math.min(2048.0D, inherited));
                }
                // The owner already owns shield and the HP-based damage reduction.
                for (MobEffectInstance effect : java.util.List.copyOf(lindver.getActiveEffects())) {
                    if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
                        lindver.removeEffect(effect.getEffect());
                }
            }
        }
        if (isStandalone(lindver)) updateSoloBossBar(level, lindver);
    }

    private static void inheritAttribute(LindverEntity avatar, ShenronBossEntity owner,
                                         net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> type,
                                         double maximum) {
        AttributeInstance attribute = avatar.getAttribute(type);
        if (attribute != null) {
            attribute.setBaseValue(Mth.clamp(owner.getAttributeValue(type), 0.0D, maximum));
        }
    }

    private static LivingEntity findTarget(ServerLevel level, LindverEntity lindver) {
        CompoundTag data = lindver.getPersistentData();
        UUID attacker = data.hasUUID(LAST_ATTACKER_TAG)
                ? data.getUUID(LAST_ATTACKER_TAG) : null;
        return LindverTacticalAI.selectTarget(level, lindver, attacker);
    }

    /**
     * Two server-authoritative, NON-HOMING attack sequences.
     * Single: teleport beside the victim, slash once for 24 + 2% target Max HP.
     * Combo: five timed slashes (20+2%, 10+1%, 24+4%, 18+3%, 50+8%).
     * Each swing has a fixed facing arc and a 5-block hitbox reach.
     * Lindver corrects its aim during the first 3 windup ticks only; after
     * that the full attack is locked and the victim can dodge its follow-ups.
     *
     * One cast = +2 Rage; its first confirmed hit adds +6 (8 total).
     * Every confirmed hit separately contributes to Death Mark.
     */
    private static void tickSpearAttack(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, double speed) {
        CompoundTag data = lindver.getPersistentData();
        int mode = data.getInt(ATTACK_MODE_TAG);
        if (mode != 0) {
            if (!data.getBoolean(ATTACK_RECORDED_TAG)) {
                rememberAttackChoice(data, mode);
                data.putBoolean(ATTACK_RECORDED_TAG, true);
            }
            advanceAttack(level, lindver, data, mode, speed);
            return;
        }

        double recoveryTarget = data.contains(RECOVERY_TARGET_TAG)
                ? Mth.clamp(data.getDouble(RECOVERY_TARGET_TAG), 12.0D, 48.0D)
                : 22.0D;
        double recovery = Math.min(recoveryTarget,
                data.getDouble(SPEAR_CHARGE_TAG) + speed);
        data.putDouble(SPEAR_CHARGE_TAG, recovery);
        if (recovery < recoveryTarget) return;

        // The ultimate is the only skill paid for with 100 real Rage.
        // It takes priority over the regular weighted-random AI pool.
        if (LindverUltimateLaserSystem.canStart(level, lindver, target)
                && LindverUltimateLaserSystem.start(level, lindver, target)) {
            data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
            data.putInt(ATTACK_MODE_TAG, ATTACK_ULTIMATE_LASER);
            data.putDouble(ATTACK_TIME_TAG, 0.0D);
            data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
            return;
        }

        // Skill 2: 3000, Skill 3: 400, Skill 1: 300,
        // Skill 4: 100, Skill 5: 660, Skill 6: 400,
        // Skill 7: 1000, Skill 8: 300 (<30% HP),
        // Skill 9: 900, Skill 10: 400, Skill 11: 200, melee: 1000.
        // WEIGHTS only; they do not consume the private 100-Rage resource.
        int meleeWeight = canStartAttack(level, lindver, target)
                ? BASIC_ATTACK_WEIGHT : 0;
        int buffWeight = LindverPowerBuffSystem.selectionWeight(level, lindver, target);
        int slashWeight = LindverAirSlashSystem.selectionWeight(level, lindver, target);
        int dragonWeight = LindverDragonVolleySystem.selectionWeight(level, lindver, target);
        int shadowWeight = LindverShadowChainSystem.selectionWeight(level, lindver, target);
        int swordWeight = LindverSwordStormSystem.selectionWeight(level, lindver, target);
        int fallingWeight = LindverFallingSwordSystem.selectionWeight(level, lindver, target);
        int diveWeight = LindverDiveSlamSystem.selectionWeight(level, lindver, target);
        int clawWeight = LindverClawFrenzySystem.selectionWeight(level, lindver, target);
        int trapWeight = LindverShadowTrapSystem.selectionWeight(level, lindver, target);
        int barrageWeight = LindverHomingBarrageSystem.selectionWeight(level, lindver, target);
        int impaleWeight = LindverImpaleSystem.selectionWeight(level, lindver, target);
        int aerialWeight = LindverAerialAssaultSystem.selectionWeight(level, lindver, target);

        // The configured points remain the base priority. Tactical context,
        // recent history and tiny timing variance make the final decision.
        meleeWeight = tacticalWeight(lindver, target, data, ATTACK_NORMAL, meleeWeight);
        buffWeight = tacticalWeight(lindver, target, data, ATTACK_POWER_BUFF, buffWeight);
        slashWeight = tacticalWeight(lindver, target, data, ATTACK_AIR_SLASH, slashWeight);
        dragonWeight = tacticalWeight(lindver, target, data, ATTACK_DRAGON_VOLLEY, dragonWeight);
        shadowWeight = tacticalWeight(lindver, target, data, ATTACK_SHADOW_CHAIN, shadowWeight);
        swordWeight = tacticalWeight(lindver, target, data, ATTACK_SWORD_STORM, swordWeight);
        fallingWeight = tacticalWeight(lindver, target, data, ATTACK_FALLING_SWORD, fallingWeight);
        diveWeight = tacticalWeight(lindver, target, data, ATTACK_DIVE_SLAM, diveWeight);
        clawWeight = tacticalWeight(lindver, target, data, ATTACK_CLAW_FRENZY, clawWeight);
        trapWeight = tacticalWeight(lindver, target, data, ATTACK_SHADOW_TRAP, trapWeight);
        barrageWeight = tacticalWeight(lindver, target, data, ATTACK_HOMING_BARRAGE, barrageWeight);
        impaleWeight = tacticalWeight(lindver, target, data, ATTACK_IMPALE, impaleWeight);
        aerialWeight = tacticalWeight(lindver, target, data, ATTACK_AERIAL_ASSAULT, aerialWeight);
        int totalWeight = meleeWeight + buffWeight + slashWeight + dragonWeight
                + shadowWeight + swordWeight + fallingWeight + diveWeight
                + clawWeight + trapWeight + barrageWeight + impaleWeight + aerialWeight;
        if (totalWeight <= 0) return;
        int choice = lindver.getRandom().nextInt(totalWeight);
        if (choice < slashWeight) {
            startAirSlash(lindver, target, data);
            return;
        }
        choice -= slashWeight;
        if (choice < dragonWeight) {
            startDragonVolley(level, lindver, target, data);
            return;
        }
        choice -= dragonWeight;
        if (choice < shadowWeight) {
            startShadowChain(level, lindver, target, data);
            return;
        }
        choice -= shadowWeight;
        if (choice < swordWeight) {
            startSwordStorm(level, lindver, target, data);
            return;
        }
        choice -= swordWeight;
        if (choice < fallingWeight) {
            startFallingSword(level, lindver, target, data);
            return;
        }
        choice -= fallingWeight;
        if (choice < diveWeight) {
            startDiveSlam(level, lindver, target, data);
            return;
        }
        choice -= diveWeight;
        if (choice < clawWeight) {
            startClawFrenzy(level, lindver, target, data);
            return;
        }
        choice -= clawWeight;
        if (choice < trapWeight) {
            startShadowTrap(level, lindver, target, data);
            return;
        }
        choice -= trapWeight;
        if (choice < barrageWeight) {
            startHomingBarrage(level, lindver, target, data);
            return;
        }
        choice -= barrageWeight;
        if (choice < impaleWeight) {
            startImpale(level, lindver, target, data);
            return;
        }
        choice -= impaleWeight;
        if (choice < aerialWeight) {
            startAerialAssault(level, lindver, target, data);
            return;
        }
        choice -= aerialWeight;
        if (choice < buffWeight && LindverPowerBuffSystem.tryCast(level, lindver, target)) {
            rememberAttackChoice(data, ATTACK_POWER_BUFF);
            data.putDouble(RECOVERY_TARGET_TAG, 16.0D + lindver.getRandom().nextInt(11));
            data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
            return;
        }
        if (meleeWeight == 0) return;

        int sequence = data.getInt(ATTACK_SEQUENCE_TAG);
        // Commit a combo only against a nearby and reasonably stationary foe.
        boolean combo = sequence % 3 == 2
                && lindver.distanceToSqr(target) <= 4.4D * 4.4D
                && target.getDeltaMovement().horizontalDistanceSqr() <= 0.35D * 0.35D
                && lindver.hasLineOfSight(target);
        if (!combo && !blinkForSingleSlash(level, lindver, target)
                && !LindverTacticalAI.inSpearArc(lindver, target,
                        LindverTacticalAI.aimAt(lindver, target, 1.5D, false)))
            return;

        // A combo never teleports between hits. The basic slash only teleports
        // BEFORE its windup, then similarly commits to a fixed attack direction.
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, combo ? ATTACK_COMBO : ATTACK_NORMAL);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putBoolean(ATTACK_HIT_RAGE_TAG, false);
        data.putInt(ATTACK_SEQUENCE_TAG, sequence + 1);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
        lindver.animateSpearStrike();
        LindverRageSystem.onSkillCast(lindver);
    }

    private static int tacticalWeight(LindverEntity lindver, LivingEntity target,
                                      CompoundTag data, int mode, int baseWeight) {
        if (baseWeight <= 0 || target == null || !target.isAlive()) return 0;
        double distance = lindver.distanceTo(target);
        boolean movingFast = target.getDeltaMovement().horizontalDistanceSqr() > 0.055D;
        boolean airborne = !target.onGround();
        boolean blocking = target instanceof Player player && player.isBlocking();
        double factor = 1.0D;

        switch (mode) {
            case ATTACK_NORMAL -> factor *= distance <= 6.0D ? 1.55D : 0.55D;
            case ATTACK_AIR_SLASH -> factor *= distance >= 9.0D ? 1.75D
                    : distance < 4.0D ? 0.45D : 1.0D;
            case ATTACK_DRAGON_VOLLEY -> factor *= distance >= 11.0D || airborne
                    ? 1.65D : distance < 5.0D ? 0.45D : 1.0D;
            case ATTACK_SHADOW_CHAIN -> factor *= distance <= 13.0D ? 1.45D : 0.72D;
            case ATTACK_SWORD_STORM -> factor *= distance >= 5.0D && distance <= 18.0D
                    ? 1.45D : 0.78D;
            case ATTACK_FALLING_SWORD -> factor *= (!movingFast || blocking) ? 1.55D : 0.62D;
            case ATTACK_DIVE_SLAM -> factor *= distance >= 7.0D || airborne ? 1.45D : 0.82D;
            case ATTACK_CLAW_FRENZY -> factor *= distance <= 8.0D ? 1.8D : 0.72D;
            case ATTACK_SHADOW_TRAP -> factor *= distance <= 7.0D || movingFast ? 1.65D : 0.9D;
            case ATTACK_HOMING_BARRAGE -> factor *= movingFast || distance >= 10.0D
                    ? 1.55D : 0.82D;
            case ATTACK_IMPALE -> factor *= distance >= 4.0D && distance <= 14.0D
                    ? (blocking ? 1.8D : 1.4D) : 0.7D;
            case ATTACK_AERIAL_ASSAULT -> factor *= distance >= 9.0D || airborne ? 1.5D : 0.8D;
            case ATTACK_POWER_BUFF -> factor *= data.getInt(LAST_ATTACK_MODE_TAG)
                    == ATTACK_POWER_BUFF ? 0.12D : 1.0D;
            default -> { }
        }

        if (mode == data.getInt(LAST_ATTACK_MODE_TAG)) factor *= 0.22D;
        else if (mode == data.getInt(PREVIOUS_ATTACK_MODE_TAG)) factor *= 0.58D;
        factor *= 0.90D + lindver.getRandom().nextDouble() * 0.20D;
        return Math.max(1, (int) Math.round(baseWeight * factor));
    }

    private static void rememberAttackChoice(CompoundTag data, int mode) {
        int last = data.getInt(LAST_ATTACK_MODE_TAG);
        if (last != 0) data.putInt(PREVIOUS_ATTACK_MODE_TAG, last);
        data.putInt(LAST_ATTACK_MODE_TAG, mode);
    }

    /** A telegraphed, straight skill; direction freezes before release. */
    private static void startAirSlash(LindverEntity lindver, LivingEntity target,
                                      CompoundTag data) {
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_AIR_SLASH);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        saveAirSlashDirection(data,
                LindverAirSlashSystem.computeLockedDirection(lindver, target));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
        lindver.animateSpearStrike();
        LindverRageSystem.onSkillCast(lindver);
    }

    /** A fixed three-second charge, with an unmistakable last-half-second cast. */
    private static void startDragonVolley(ServerLevel level, LindverEntity lindver,
                                          LivingEntity target, CompoundTag data) {
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_DRAGON_VOLLEY);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        saveDragonAim(data, LindverDragonVolleySystem.computeDirection(lindver, target));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
        LindverRageSystem.onSkillCast(lindver);
        level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 1.2F, 0.68F);
    }

    /** Five-stage dash skill; only the server-owned system may deal damage. */
    private static void startShadowChain(ServerLevel level, LindverEntity lindver,
                                         LivingEntity target, CompoundTag data) {
        if (!LindverShadowChainSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_SHADOW_CHAIN);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 5: timed ascent, eight orbiting 3D blades, sequential straight launches. */
    private static void startSwordStorm(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, CompoundTag data) {
        if (!LindverSwordStormSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_SWORD_STORM);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 6: a full six-second giant-sword channel, then one falling AoE. */
    private static void startFallingSword(ServerLevel level, LindverEntity lindver,
                                         LivingEntity target, CompoundTag data) {
        if (!LindverFallingSwordSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_FALLING_SWORD);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, true));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 7: collision-tested leap and one locked-position physical impact. */
    private static void startDiveSlam(ServerLevel level, LindverEntity lindver,
                                      LivingEntity target, CompoundTag data) {
        if (!LindverDiveSlamSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_DIVE_SLAM);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 8: four Void claw hits, available only under 30% owner HP. */
    private static void startClawFrenzy(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, CompoundTag data) {
        if (!LindverClawFrenzySystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_CLAW_FRENZY);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 9: evasive backward dash; trap persists 6 real seconds. */
    private static void startShadowTrap(ServerLevel level, LindverEntity lindver,
                                        LivingEntity target, CompoundTag data) {
        if (!LindverShadowTrapSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_SHADOW_TRAP);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 10: invulnerable ascent, 5x5 homing orbs, locked target slam. */
    private static void startHomingBarrage(ServerLevel level, LindverEntity lindver,
                                           LivingEntity target, CompoundTag data) {
        if (!LindverHomingBarrageSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_HOMING_BARRAGE);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(false);
    }

    /** Skill 11: committed rush, 3 seconds impaled, physical throw. */
    private static void startImpale(ServerLevel level, LindverEntity lindver,
                                    LivingEntity target, CompoundTag data) {
        if (!LindverImpaleSystem.start(level, lindver, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_IMPALE);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putFloat(ATTACK_FACING_TAG,
                LindverTacticalAI.aimAt(lindver, target, 0.0D, false));
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
        lindver.getNavigation().stop();
        lindver.setCombatAnimationActive(true);
    }

    /** Skill 12: forty WORLD seconds of flying, with a shield-dependent cancel. */
    private static void startAerialAssault(ServerLevel level, LindverEntity caster,
                                           LivingEntity target, CompoundTag data) {
        if (!LindverAerialAssaultSystem.start(level, caster, target)) return;
        data.putUUID(ATTACK_VICTIM_TAG, target.getUUID());
        data.putInt(ATTACK_MODE_TAG, ATTACK_AERIAL_ASSAULT);
        data.putDouble(ATTACK_TIME_TAG, 0.0D);
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
    }

    private static void saveDragonAim(CompoundTag data, Vec3 direction) {
        data.putDouble(DRAGON_AIM_X, direction.x);
        data.putDouble(DRAGON_AIM_Y, direction.y);
        data.putDouble(DRAGON_AIM_Z, direction.z);
    }

    private static void saveAirSlashDirection(CompoundTag data, Vec3 direction) {
        data.putDouble(AIR_AIM_X, direction.x);
        data.putDouble(AIR_AIM_Y, direction.y);
        data.putDouble(AIR_AIM_Z, direction.z);
    }

    private static boolean canStartAttack(ServerLevel level, LindverEntity lindver,
                                          LivingEntity target) {
        return LindverTacticalAI.isEnemy(level, lindver, target)
                && lindver.distanceToSqr(target) <= 16.0D * 16.0D
                && (lindver.hasLineOfSight(target)
                        || lindver.distanceToSqr(target) > 6.0D * 6.0D);
    }

    /** Single-attack teleport; no teleport between combo strikes. */
    private static boolean blinkForSingleSlash(ServerLevel level, LindverEntity lindver,
                                               LivingEntity target) {
        return LindverTacticalAI.blinkNear(level, lindver, target, true);
    }

    private static void advanceAttack(ServerLevel level, LindverEntity lindver,
                                      CompoundTag data, int mode, double speed) {
        if (mode == ATTACK_ULTIMATE_LASER) {
            LindverUltimateLaserSystem.advance(level, lindver);
            if (!LindverUltimateLaserSystem.isActive(lindver)) finishAttack(lindver, data);
            return;
        }
        LivingEntity target = null;
        if (data.hasUUID(ATTACK_VICTIM_TAG)) {
            Entity found = level.getEntity(data.getUUID(ATTACK_VICTIM_TAG));
            if (found instanceof LivingEntity living) target = living;
        }
        if (target == null || !target.isAlive() || !target.level().equals(level)) {
            finishAttack(lindver, data);
            return;
        }

        if (mode == ATTACK_AERIAL_ASSAULT) {
            LindverAerialAssaultSystem.advance(level, lindver, target);
            if (!LindverAerialAssaultSystem.isActive(lindver)) finishAttack(lindver, data);
            return;
        }

        // First windup only: settle aim before the attack is committed.
        // No tracking, teleporting or target switching between combo hits.
        lindver.getNavigation().stop();
        double previous = data.getDouble(ATTACK_TIME_TAG);
        if (mode == ATTACK_FALLING_SWORD
                && previous < LindverFallingSwordSystem.CHARGE_TICKS) {
            data.putFloat(ATTACK_FACING_TAG,
                    LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
        } else if (mode == ATTACK_DRAGON_VOLLEY && previous < DRAGON_ANIMATION_START) {
            // Charging is NOT a homing projectile. Aim settles before release.
            data.putFloat(ATTACK_FACING_TAG,
                    LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
            saveDragonAim(data, LindverDragonVolleySystem.computeDirection(lindver, target));
        } else if (mode != ATTACK_DIVE_SLAM
                && mode != ATTACK_CLAW_FRENZY
                && mode != ATTACK_SHADOW_TRAP
                && mode != ATTACK_HOMING_BARRAGE
                && mode != ATTACK_IMPALE && previous < 3.0D) {
            data.putFloat(ATTACK_FACING_TAG,
                    LindverTacticalAI.aimAt(lindver, target, 1.5D, false));
            if (mode == ATTACK_AIR_SLASH)
                saveAirSlashDirection(data,
                        LindverAirSlashSystem.computeLockedDirection(lindver, target));
        }
        float lockedYaw = data.getFloat(ATTACK_FACING_TAG);
        lindver.setYRot(lockedYaw);
        lindver.setYBodyRot(lockedYaw);
        lindver.setYHeadRot(lockedYaw);
        // Hold horizontal position but never suspend the boss in mid-air.
        lindver.setDeltaMovement(0.0D, lindver.getDeltaMovement().y, 0.0D);
        // Precise 3s / 6s world-time channels. Other attacks accelerate
        // by HP loss, and the giant blade's FALL speed accelerates too.
        double elapsed = previous + (mode == ATTACK_DRAGON_VOLLEY
                || mode == ATTACK_FALLING_SWORD
                ? 1.0D : Math.max(1.0D, Math.min(1.99D, speed)));
        data.putDouble(ATTACK_TIME_TAG, elapsed);

        if (mode == ATTACK_NORMAL) {
            if (previous < NORMAL_HIT_TICK && elapsed >= NORMAL_HIT_TICK)
                applySlash(level, lindver, data, target, 24.0D, 0.02D, 0, false);
            if (elapsed >= NORMAL_FINISH_TICK) finishAttack(lindver, data);
        } else if (mode == ATTACK_AIR_SLASH) {
            if (previous < AIR_SLASH_HIT_TICK && elapsed >= AIR_SLASH_HIT_TICK) {
                Vec3 lockedDirection = new Vec3(data.getDouble(AIR_AIM_X),
                        data.getDouble(AIR_AIM_Y), data.getDouble(AIR_AIM_Z));
                LindverAirSlashSystem.launch(level, lindver, lockedDirection);
            }
            if (elapsed >= NORMAL_FINISH_TICK) finishAttack(lindver, data);
        } else if (mode == ATTACK_DRAGON_VOLLEY) {
            if (elapsed <= LindverDragonVolleySystem.CHARGE_TICKS)
                LindverDragonVolleySystem.emitCharge(level, lindver, elapsed);
            if (previous < DRAGON_ANIMATION_START
                    && elapsed >= DRAGON_ANIMATION_START) {
                lindver.setCombatAnimationActive(true);
                lindver.animateSpearStrike();
            }
            if (previous < LindverDragonVolleySystem.CHARGE_TICKS
                    && elapsed >= LindverDragonVolleySystem.CHARGE_TICKS) {
                Vec3 locked = new Vec3(data.getDouble(DRAGON_AIM_X),
                        data.getDouble(DRAGON_AIM_Y), data.getDouble(DRAGON_AIM_Z));
                LindverDragonVolleySystem.launchVolley(level, lindver, locked);
            }
            if (elapsed >= DRAGON_CAST_FINISH) finishAttack(lindver, data);
        } else if (mode == ATTACK_SHADOW_CHAIN) {
            LindverShadowChainSystem.advance(level, lindver, target, previous, elapsed);
            if (elapsed >= LindverShadowChainSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_SWORD_STORM) {
            LindverSwordStormSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverSwordStormSystem.isActive(lindver)
                    || elapsed >= LindverSwordStormSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_FALLING_SWORD) {
            LindverFallingSwordSystem.advance(level, lindver, target, previous, elapsed);
            if (elapsed >= LindverFallingSwordSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_DIVE_SLAM) {
            LindverDiveSlamSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverDiveSlamSystem.isActive(lindver)
                    || elapsed >= LindverDiveSlamSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_CLAW_FRENZY) {
            LindverClawFrenzySystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverClawFrenzySystem.isActive(lindver)
                    || elapsed >= LindverClawFrenzySystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_SHADOW_TRAP) {
            LindverShadowTrapSystem.advance(level, lindver, previous, elapsed);
            if (!LindverShadowTrapSystem.isActive(lindver)
                    || elapsed >= LindverShadowTrapSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_HOMING_BARRAGE) {
            LindverHomingBarrageSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverHomingBarrageSystem.isActive(lindver)
                    || elapsed >= LindverHomingBarrageSystem.FINISH_TICK)
                finishAttack(lindver, data);
        } else if (mode == ATTACK_IMPALE) {
            LindverImpaleSystem.advance(level, lindver, target, previous, elapsed);
            if (!LindverImpaleSystem.isActive(lindver))
                finishAttack(lindver, data);
        } else if (mode == ATTACK_COMBO) {
            for (int stage = 0; stage < COMBO_HIT_TICKS.length; stage++) {
                double animationTick = stage * 11.0D;
                if (stage > 0 && previous < animationTick && elapsed >= animationTick)
                    lindver.animateSpearStrike();
                if (previous < COMBO_HIT_TICKS[stage]
                        && elapsed >= COMBO_HIT_TICKS[stage])
                    applySlash(level, lindver, data, target,
                            COMBO_BASE_DAMAGE[stage], COMBO_MAX_HP_RATIO[stage],
                            stage, true);
            }
            if (elapsed >= COMBO_FINISH_TICK) finishAttack(lindver, data);
        } else {
            finishAttack(lindver, data);
        }
    }

    /** Physical damage with the same reflection guard as Lindver's spear. */
    public static boolean dealAttributedPhysicalDamage(LindverEntity lindver,
                                                       LivingEntity victim, float damage) {
        return dealAttributedDamage(lindver, victim,
                lindver.damageSources().mobAttack(lindver), damage);
    }

    /** Applies any Lindver damage source while preserving reflection attribution. */
    public static boolean dealAttributedDamage(LindverEntity lindver,
                                               LivingEntity victim,
                                               DamageSource source, float damage) {
        if (!Float.isFinite(damage) || damage <= 0.0F || !victim.isAlive()) return false;
        UUID previous = ATTACKER_IN_PROGRESS.get();
        ATTACKER_IN_PROGRESS.set(lindver.getUUID());
        try {
            return victim.hurt(source, damage);
        } finally {
            if (previous == null) ATTACKER_IN_PROGRESS.remove();
            else ATTACKER_IN_PROGRESS.set(previous);
        }
    }

    /** Starts the hit-rate cooldown only after shield/HP handling accepted a hit. */
    public static void recordSuccessfulIncomingDamage(LindverEntity lindver) {
        if (lindver != null && !lindver.level().isClientSide)
            lindver.getPersistentData().putLong(LAST_DAMAGE_TICK_TAG,
                    lindver.level().getGameTime());
    }

    /**
     * Collision is evaluated at the real impact tick against the victim's
     * bounding box and the arc locked before the first strike. No homing.
     */
    private static void applySlash(ServerLevel level, LindverEntity lindver, CompoundTag data,
                                   LivingEntity target, double base, double hpRatio,
                                   int stage, boolean combo) {
        if (!LindverTacticalAI.isEnemy(level, lindver, target)
                || !lindver.hasLineOfSight(target)
                || !LindverTacticalAI.inSpearArc(lindver, target,
                        data.getFloat(ATTACK_FACING_TAG)))
            return;

        float damage = (float) Math.min(Float.MAX_VALUE,
                base + Math.max(0.0D, target.getMaxHealth()) * hpRatio);
        if (!Float.isFinite(damage) || damage <= 0.0F) return;

        // Minecraft's usual 10-tick hit i-frames must not silently swallow
        // the combo's 2nd..5th strikes, especially with the HP-speed passive.
        int oldInvulnerable = target.invulnerableTime;
        if (combo && stage > 0) target.invulnerableTime = 0;
        boolean landed;
        ATTACKER_IN_PROGRESS.set(lindver.getUUID());
        try {
            landed = target.hurt(lindver.damageSources().mobAttack(lindver), damage);
        } finally {
            if (combo && stage > 0)
                target.invulnerableTime = Math.max(oldInvulnerable,
                        target.invulnerableTime);
            ATTACKER_IN_PROGRESS.remove();
        }
        if (!landed) return;

        if (!data.getBoolean(ATTACK_HIT_RAGE_TAG)) {
            LindverRageSystem.onSkillHit(lindver);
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

    private static void finishAttack(LindverEntity lindver, CompoundTag data) {
        int finishedMode = data.getInt(ATTACK_MODE_TAG);
        if (finishedMode == ATTACK_AERIAL_ASSAULT)
            LindverAerialAssaultSystem.finish(lindver);
        if (finishedMode == ATTACK_ULTIMATE_LASER)
            LindverUltimateLaserSystem.finish(lindver);
        if (finishedMode == ATTACK_IMPALE)
            LindverImpaleSystem.finish(lindver);
        if (finishedMode == ATTACK_HOMING_BARRAGE)
            LindverHomingBarrageSystem.finish(lindver);
        if (finishedMode == ATTACK_SHADOW_TRAP)
            LindverShadowTrapSystem.finish(lindver);
        if (finishedMode == ATTACK_CLAW_FRENZY)
            LindverClawFrenzySystem.finish(lindver);
        if (finishedMode == ATTACK_DIVE_SLAM)
            LindverDiveSlamSystem.finish(lindver);
        if (finishedMode == ATTACK_FALLING_SWORD
                && lindver.level() instanceof ServerLevel fallingLevel)
            LindverFallingSwordSystem.finish(fallingLevel, lindver);
        if (finishedMode == ATTACK_SWORD_STORM
                && lindver.level() instanceof ServerLevel swordLevel)
            LindverSwordStormSystem.finish(swordLevel, lindver);
        if (finishedMode == ATTACK_SHADOW_CHAIN
                && lindver.level() instanceof ServerLevel level) {
            LivingEntity victim = null;
            if (data.hasUUID(ATTACK_VICTIM_TAG)
                    && level.getEntity(data.getUUID(ATTACK_VICTIM_TAG)) instanceof LivingEntity found)
                victim = found;
            LindverShadowChainSystem.finish(level, lindver, victim);
        }
        lindver.setCombatAnimationActive(false);
        data.remove(ATTACK_MODE_TAG);
        data.remove(ATTACK_TIME_TAG);
        data.remove(ATTACK_VICTIM_TAG);
        data.remove(ATTACK_FACING_TAG);
        data.remove(ATTACK_HIT_RAGE_TAG);
        data.remove(ATTACK_RECORDED_TAG);
        data.remove(AIR_AIM_X);
        data.remove(AIR_AIM_Y);
        data.remove(AIR_AIM_Z);
        data.remove(DRAGON_AIM_X);
        data.remove(DRAGON_AIM_Y);
        data.remove(DRAGON_AIM_Z);
        int baseRecovery = switch (finishedMode) {
            case ATTACK_DRAGON_VOLLEY, ATTACK_FALLING_SWORD,
                 ATTACK_HOMING_BARRAGE, ATTACK_ULTIMATE_LASER -> 27;
            case ATTACK_SHADOW_CHAIN, ATTACK_SWORD_STORM,
                 ATTACK_AERIAL_ASSAULT -> 23;
            default -> 17;
        };
        data.putDouble(RECOVERY_TARGET_TAG,
                baseRecovery + lindver.getRandom().nextInt(12));
        // Cooldown remains at zero until the next combat tick begins.
        data.putDouble(SPEAR_CHARGE_TAG, 0.0D);
    }

    private static void applyWeakeningAura(ServerLevel level, LindverEntity lindver) {
        AABB area = new AABB(lindver.getX() - HALF_AURA, level.getMinBuildHeight(),
                lindver.getZ() - HALF_AURA, lindver.getX() + HALF_AURA,
                level.getMaxBuildHeight(), lindver.getZ() + HALF_AURA);
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(lindver);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.isAlive() && entity != lindver && entity != owner
                        && !lindver.isAlliedTo(entity)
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

    private static void updateSoloBossBar(ServerLevel level, LindverEntity lindver) {
        UUID id = lindver.getUUID();
        ServerBossEvent bar = SOLO_BARS.computeIfAbsent(id,
                ignored -> new ServerBossEvent(Component.literal("Lindver"),
                        BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS));
        bar.setProgress(Mth.clamp(lindver.getHealth() / SOLO_HEALTH, 0.0F, 1.0F));
        Set<UUID> viewers = SOLO_VIEWERS.computeIfAbsent(id, ignored -> new HashSet<>());
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(lindver) <= 96.0D * 96.0D) {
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
        if (!(event.getEntity() instanceof LindverEntity lindver)) return;
        LindverAerialAssaultSystem.finish(lindver);
        LindverUltimateLaserSystem.finish(lindver);
        if (!isStandalone(lindver)) return;
        UUID id = lindver.getUUID();
        ServerBossEvent bar = SOLO_BARS.remove(id);
        SOLO_VIEWERS.remove(id);
        if (bar != null) bar.removeAllPlayers();
    }
}
