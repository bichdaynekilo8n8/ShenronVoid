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
    private static final double TARGET_PERIOD_TICKS = 10.0D;
    private static final double SPEAR_CLOSE_TICKS = 36.0D;
    private static final double SPEAR_EXTENDED_TICKS = 20.0D;
    private static final int DAMAGE_INTERVAL_TICKS = 40;
    private static final float MAX_DAMAGE_PER_HIT = 100.0F;
    private static final float SOLO_HEALTH = 1000.0F;
    private static final double SPEAR_REACH = 5.0D;
    private static final double HALF_AURA = 32.0D;
    private static final ThreadLocal<Boolean> ATTACK_IN_PROGRESS =
            ThreadLocal.withInitial(() -> false);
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
                || source.is(DamageTypes.THORNS) || ATTACK_IN_PROGRESS.get()) return true;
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
        double focus = clock.getDouble(TARGET_CHARGE_TAG) + speed;
        if (focus >= TARGET_PERIOD_TICKS) {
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

    /** A personal tick-rate clock accelerates BOTH normal and extended spear attacks. */
    private static void tickSpearAttack(ServerLevel level, Warden warden,
                                        LivingEntity target, double speed) {
        CompoundTag clock = warden.getPersistentData();
        boolean extended = target != null && warden.distanceToSqr(target) >= 2.8D * 2.8D;
        double required = extended ? SPEAR_EXTENDED_TICKS : SPEAR_CLOSE_TICKS;
        double charge = Math.min(required, clock.getDouble(SPEAR_CHARGE_TAG)) + speed;
        if (target == null || !target.isAlive() || target == warden
                || target.level() != level
                || warden.distanceToSqr(target) > SPEAR_REACH * SPEAR_REACH
                || !warden.hasLineOfSight(target)
                || target instanceof Player p && (p.isCreative() || p.isSpectator())) {
            clock.putDouble(SPEAR_CHARGE_TAG, Math.min(required, charge));
            return;
        }
        if (charge < required) {
            clock.putDouble(SPEAR_CHARGE_TAG, charge);
            return;
        }
        clock.putDouble(SPEAR_CHARGE_TAG, Math.max(0.0D, charge - required));
        float damage = (float) warden.getAttributeValue(Attributes.ATTACK_DAMAGE);
        LindverRageSystem.onSkillCast(warden);
        boolean landed;
        ATTACK_IN_PROGRESS.set(true);
        try {
            landed = target.hurt(warden.damageSources().mobAttack(warden), damage);
        } finally {
            ATTACK_IN_PROGRESS.remove();
        }
        if (landed) {
            LindverRageSystem.onSkillHit(warden);
            if (warden instanceof LindverEntity lindver) lindver.animateSpearStrike();
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5D,
                    target.getZ(), 4, 0.35D, 0.5D, 0.35D, 0.01D);
        }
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
