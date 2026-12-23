package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModDamageTypes;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.bich.shenron.entity.LindverEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Lindver's unique passive 2: Death Mark.
 *
 * A server-authoritative, persistent entity tag (NOT a removable MobEffect).
 * Each confirmed attack adds one stack, refreshes the 200-tick lifetime, and
 * the seventh attack consumes all stacks for Void damage equal to 18% of the
 * victim's CURRENT missing health. Milk, /effect clear and potion cleanses
 * cannot remove the mark because it is not part of the MobEffect system.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverDeathMarkSystem {
    private static final String MARK_KEY = "ShenronVoidLindverDeathMark";
    private static final String STACK_KEY = "Stacks";
    private static final String EXPIRES_KEY = "ExpiresAt";
    private static final String CASTER_KEY = "Caster";
    private static final String LAST_HIT_KEY = "LastHitTick";
    private static final String ARENA_KEY = "ArenaEncounter";
    private static final int MARK_TICKS = 200;
    private static final int MAX_STACKS = 7;

    // The burst itself is an attributed Lindver hit. Never recursively mark it.
    private static final ThreadLocal<Boolean> BURST_IN_PROGRESS =
            ThreadLocal.withInitial(() -> false);

    private LindverDeathMarkSystem() {}
    public static int stacks(LindverEntity caster,LivingEntity target){
        CompoundTag mark=target.getPersistentData().getCompound(MARK_KEY);
        return mark.hasUUID(CASTER_KEY)&&mark.getUUID(CASTER_KEY).equals(caster.getUUID())
                &&active(target,mark)
                &&com.bich.shenron.temporal.TemporalEntityTime.time(target)<mark.getLong(EXPIRES_KEY)
                ?Math.max(0,Math.min(6,mark.getInt(STACK_KEY))):0;
    }

    /** Ultimate Laser directly mutates HP, so no LivingDamageEvent.Post is fired. */
    public static void onDirectVoidHit(ServerLevel level, LindverEntity caster, LivingEntity victim) {
        if (!BURST_IN_PROGRESS.get() && victim != null && victim.isAlive()
                && LindverTacticalAI.isEnemy(level, caster, victim))
            addStack(level, caster, victim);
    }

    /** Count confirmed non-blocked impacts, including hits absorbed by golden hearts. */
    @SubscribeEvent
    public static void onLindverHit(LivingDamageEvent.Post event) {
        if (BURST_IN_PROGRESS.get() || !(event.getEntity().level() instanceof ServerLevel level))
            return;
        Entity source = event.getSource().getEntity();
        if (!(source instanceof LindverEntity lindver) || !LindverCombatController.isLindver(lindver))
            return;

        LivingEntity target = event.getEntity();
        if (!target.isAlive() || !LindverTacticalAI.isEnemy(level, lindver, target)) return;

        float original = event.getOriginalDamage();
        if (!Float.isFinite(original) || original <= 0.0F
                || event.getBlockedDamage() >= original) return;
        // NeoForge fires Post even if the target lost 0 health. Do not give
        // free stacks for attacks fully negated by immunity/resistance, but
        // a genuine hit absorbed by absorption hearts still counts as a hit.
        float healthDamage = event.getNewDamage();
        float absorbed = event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if ((!Float.isFinite(healthDamage) || healthDamage <= 0.0F)
                && (!Float.isFinite(absorbed) || absorbed <= 0.0F)) return;

        addStack(level, lindver, target);
    }

    private static void addStack(ServerLevel level, LindverEntity lindver, LivingEntity target) {
        CompoundTag root = target.getPersistentData();
        CompoundTag previous = root.contains(MARK_KEY, Tag.TAG_COMPOUND)
                ? root.getCompound(MARK_KEY) : new CompoundTag();
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(target);
        int stacks = LindverPassiveRules.nextMark(
                previous.getInt(STACK_KEY), previous.getLong(EXPIRES_KEY),
                previous.getLong(LAST_HIT_KEY),
                previous.hasUUID(CASTER_KEY) ? previous.getUUID(CASTER_KEY) : null,
                lindver.getUUID(), now);
        if (stacks < 0) return;

        CompoundTag mark = new CompoundTag();
        mark.putUUID(CASTER_KEY, lindver.getUUID());
        if (lindver.isPhaseFiveShadow()) mark.putBoolean("InheritedVisual", true);
        var arena = AltarEncounter.owner(lindver);
        if (arena != null) mark.putUUID(ARENA_KEY, arena);
        mark.putLong(LAST_HIT_KEY, now);
        mark.putLong(EXPIRES_KEY, now + MARK_TICKS);

        if (stacks >= MAX_STACKS) {
            // A one-tick tombstone prevents multi-component attacks from creating
            // a fresh stack immediately after the seventh stack bursts.
            mark.putInt(STACK_KEY, 0);
            mark.putLong(EXPIRES_KEY, now + 1L);
            root.put(MARK_KEY, mark);
            burst(level, lindver, target);
            return;
        }

        mark.putInt(STACK_KEY, stacks);
        root.put(MARK_KEY, mark);

        double cy = target.getY() + target.getBbHeight() * 0.65D;
        if (lindver.isPhaseFiveShadow()) publishMark(level, target, stacks);
        else {
            level.sendParticles(ParticleTypes.PORTAL, target.getX(), cy, target.getZ(),
                    5 + stacks * 2, 0.35D, 0.45D, 0.35D, 0.07D);
            level.sendParticles(ParticleTypes.SOUL, target.getX(), cy, target.getZ(),
                    Math.min(5, stacks), 0.25D, 0.35D, 0.25D, 0.01D);
        }
        if (target instanceof ServerPlayer player) {
            player.displayClientMessage(Component.literal(
                    "☠ Dấu Ấn Tử Vong " + stacks + "/7 — 10s")
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
        }
    }

    /** After the triggering hit: 18% of maxHealth - currentHealth, not max HP. */
    private static void burst(ServerLevel level, LindverEntity lindver, LivingEntity target) {
        ArenaResonance.instant(lindver, ArenaResonanceProfile.LINDVER_DEATH_MARK, target.position());
        double maxHp = target.getMaxHealth();
        double currentHp = target.getHealth();
        double damage = LindverPassiveRules.burstDamage(maxHp, currentHp);

        double cy = target.getY() + target.getBbHeight() * 0.5D;
        if (lindver.isPhaseFiveShadow()) {
            var at = target.getBoundingBox().getCenter();
            SkillMomentPacket.instant(level, SkillMomentPacket.Kind.SHADE_BURST, target.getId(), at, at, target.getBbWidth());
        } else {
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    target.getX(), cy, target.getZ(), 48,
                    0.65D, 0.8D, 0.65D, 0.13D);
            level.sendParticles(ParticleTypes.SOUL,
                    target.getX(), cy, target.getZ(), 25,
                    0.5D, 0.7D, 0.5D, 0.08D);
            level.sendParticles(ParticleTypes.EXPLOSION,
                    target.getX(), cy, target.getZ(), 2,
                    0.35D, 0.5D, 0.35D, 0.0D);
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 1.5F, 0.6F);
        if (target instanceof ServerPlayer player) {
            player.displayClientMessage(Component.literal(
                    "☠ DẤU ẤN TỬ VONG BỘC PHÁT!")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }

        if (!Double.isFinite(damage) || damage <= 0.0D || !target.isAlive()) return;

        int previousInvulnerability = target.invulnerableTime;
        BURST_IN_PROGRESS.set(true);
        try {
            // The final stack's triggering hit has already set vanilla i-frames.
            // Clear them only around the Void burst, then restore the longer
            // remaining protection so the passive cannot weaken its victim's
            // normal hit cooldown for unrelated attacks.
            target.invulnerableTime = 0;
            target.hurt(target.damageSources().source(ModDamageTypes.SHENRON_VOID, lindver),
                    (float) Math.min(damage, Float.MAX_VALUE));
        } finally {
            target.invulnerableTime = Math.max(previousInvulnerability,
                    target.invulnerableTime);
            BURST_IN_PROGRESS.remove();
        }
    }

    /** Wall-clock-independent game tick expiry; persists through logout/reload. */
    @SubscribeEvent
    public static void onMarkedEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity target)
                || !(target.level() instanceof ServerLevel level)) return;
        CompoundTag data = target.getPersistentData();
        if (!data.contains(MARK_KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag mark = data.getCompound(MARK_KEY);
        int stacks = mark.getInt(STACK_KEY);
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(target);
        if (!target.isAlive() || !active(target, mark) || stacks >= MAX_STACKS
                || now >= mark.getLong(EXPIRES_KEY)
                || (stacks <= 0 && now > mark.getLong(LAST_HIT_KEY))) {
            data.remove(MARK_KEY);
            return;
        }

        if (stacks > 0 && target.tickCount % 10 == 0) {
            if (mark.getBoolean("InheritedVisual")) publishMark(level, target, stacks);
            else level.sendParticles(ParticleTypes.PORTAL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.75D,
                    target.getZ(), Math.min(7, stacks + 1),
                    0.32D, 0.45D, 0.32D, 0.015D);
        }
    }

    private static void publishMark(ServerLevel level, LivingEntity target, int stacks) {
        var at = target.getBoundingBox().getCenter();
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.SHADE_MARK, target.getId(), at, at, .32F + stacks * .055F);
    }

    private static boolean active(LivingEntity target, CompoundTag mark) {
        return !mark.hasUUID(ARENA_KEY) || AltarEncounter.activeFor(target, mark.getUUID(ARENA_KEY));
    }
}
