package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.odm.ODMFlight;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class DivineSuppression {
    private static final ResourceLocation SPEED = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "divine_suppression");
    private static final AttributeModifier LOCK = new AttributeModifier(SPEED, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier SLOW = new AttributeModifier(SPEED, -.45, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Map<LivingEntity, Hit> HITS = new WeakHashMap<>();

    private record Hit(UUID owner, long start) {}

    private DivineSuppression() {}

    public static int age(LivingEntity target) {
        if (target == null) return -1;
        var effect = target.getEffect(ModMobEffects.DIVINE_SUPPRESSION);
        return effect == null ? -1 : PunishmentTimeline.RECOVERED - effect.getDuration();
    }

    public static boolean hard(LivingEntity target) { return PunishmentTimeline.hard(age(target)); }
    public static boolean grounds(LivingEntity target) { return PunishmentTimeline.grounds(age(target)); }

    static void apply(ShenronBossEntity owner, LivingEntity target) {
        if (!target.isAlive() || target.isSpectator() || target instanceof ShenronBossEntity
                || target instanceof Player player && player.isCreative()) return;
        long now = target.level().getGameTime();
        var hit = HITS.get(target);
        if (hit != null && PunishmentTimeline.immune(now - hit.start)) return;
        var marker = new MobEffectInstance(ModMobEffects.DIVINE_SUPPRESSION,
                PunishmentTimeline.RECOVERED, 0, false, false, false);
        if (!target.addEffect(marker)) return;
        HITS.put(target, new Hit(owner.getUUID(), now));
        target.stopUsingItem();
        target.stopRiding();
        target.setSprinting(false);
        target.setDeltaMovement(target.getDeltaMovement().multiply(0, 1, 0));
        target.hurtMarked = true;
        if (target instanceof ServerPlayer player) ODMFlight.clear(player);
        ground(target);
        speed(target, LOCK);
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity target) || target.level().isClientSide) return;
        var hit = HITS.get(target);
        if (hit == null) return;
        long elapsed = target.level().getGameTime() - hit.start;
        if (!PunishmentTimeline.immune(elapsed)) {
            forget(target);
            return;
        }
        if (age(target) < 0) {
            speed(target, null);
            return;
        }
        if (target.isSpectator() || target instanceof Player player && player.isCreative()) {
            clear(target);
            return;
        }
        if (grounds(target)) ground(target);
        if (hard(target)) {
            target.setSprinting(false);
            target.setJumping(false);
            target.xxa = target.zza = 0;
            if (target.isUsingItem()) target.stopUsingItem();
            if (target instanceof Mob mob) mob.getNavigation().stop();
        }
        speed(target, hard(target) ? LOCK : grounds(target) ? SLOW : null);
    }

    private static void ground(LivingEntity target) {
        if (target instanceof ServerPlayer player) {
            if (player.isFallFlying()) player.stopFallFlying();
            if (player.getAbilities().flying) {
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }
    }

    private static void speed(LivingEntity target, AttributeModifier modifier) {
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.getModifier(SPEED) == modifier) return;
        speed.removeModifier(SPEED);
        if (modifier != null) speed.addTransientModifier(modifier);
    }

    static void release(ShenronBossEntity owner) {
        HITS.forEach((target, hit) -> {
            if (hit.owner.equals(owner.getUUID())) clear(target);
        });
    }

    private static void clear(LivingEntity target) {
        target.removeEffect(ModMobEffects.DIVINE_SUPPRESSION);
        speed(target, null);
    }

    private static void forget(LivingEntity target) {
        HITS.remove(target);
        clear(target);
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof LivingEntity target) {
            if (target.hasEffect(ModMobEffects.LEGACY_HEAVENLY_IMPACT)) target.removeEffect(ModMobEffects.LEGACY_HEAVENLY_IMPACT);
            if (target.hasEffect(ModMobEffects.DIVINE_SUPPRESSION) && !HITS.containsKey(target)) clear(target);
        }
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (event.getEntity() instanceof ShenronBossEntity owner) release(owner);
        if (event.getEntity() instanceof LivingEntity target && HITS.containsKey(target)) forget(target);
    }

    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity owner) release(owner);
        if (HITS.containsKey(event.getEntity())) forget(event.getEntity());
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (HITS.containsKey(event.getEntity())) forget(event.getEntity());
    }
}
