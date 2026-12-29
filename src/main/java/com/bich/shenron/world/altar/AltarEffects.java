package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.List;

/** Revoke arena-applied debuffs at the boundary without stripping unrelated potion effects. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class AltarEffects {
    private static final String TAG = "ShenronAltarEffects";
    private AltarEffects() { }

    public static void apply(Entity source, LivingEntity victim, MobEffectInstance effect) {
        if (effect.isVisible() && (source instanceof com.bich.shenron.entity.ShenronBossEntity
                || source instanceof com.bich.shenron.entity.LindverEntity shade && shade.isPhaseFiveShadow()
                || source instanceof net.minecraft.world.entity.monster.warden.Warden warden
                        && com.bich.shenron.combat.ShenronWardenSummon.marked(warden))) {
            effect = new MobEffectInstance(effect.getEffect(), effect.getDuration(), effect.getAmplifier(),
                    effect.isAmbient(), false, effect.showIcon());
        }
        var owner = AltarEncounter.owner(source);
        if (owner == null) {
            victim.addEffect(effect);
            return;
        }
        if (!AltarEncounter.affects(source, victim) || !(victim.level() instanceof ServerLevel level)) return;
        var data = victim.getPersistentData();
        var effects = data.getCompound(TAG);
        String key = effect.getEffect().unwrapKey().orElseThrow().location().toString();
        var existing = victim.getEffect(effect.getEffect());
        var entry = effects.getCompound(key);
        long now = level.getServer().overworld().getGameTime();
        if (!entry.hasUUID("Owner") || existing == null) {
            entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            entry.putLong("Started", now);
            if (existing != null) entry.put("Previous", existing.save());
        }
        if (!victim.addEffect(effect) && existing == null) return;
        var current = victim.getEffect(effect.getEffect());
        if (current == null) return;
        entry.putInt("Amplifier", current.getAmplifier());
        entry.putInt("AppliedAmplifier", effect.getAmplifier());
        entry.putInt("MaximumDuration", Math.max(entry.getInt("MaximumDuration"), current.getDuration()));
        effects.put(key, entry);
        data.put(TAG, effects);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity victim) reconcile(victim, false);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        reconcile(event.getEntity(), false);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        reconcile(event.getEntity(), true);
    }

    static void reconcile(LivingEntity victim, boolean leaving) {
        if (!(victim.level() instanceof ServerLevel level) || !victim.getPersistentData().contains(TAG)) return;
        var effects = victim.getPersistentData().getCompound(TAG);
        long now = level.getServer().overworld().getGameTime();
        for (String name : List.copyOf(effects.getAllKeys())) {
            var entry = effects.getCompound(name);
            var key = ResourceLocation.tryParse(name);
            var type = key == null ? null : BuiltInRegistries.MOB_EFFECT.getHolder(key).orElse(null);
            var current = type == null ? null : victim.getEffect(type);
            if (current != null && !leaving && entry.hasUUID("Owner")
                    && AltarEncounter.activeFor(victim, entry.getUUID("Owner"))) continue;
            effects.remove(name);
            if (current == null || (current.getAmplifier() != entry.getInt("Amplifier")
                    && current.getAmplifier() != entry.getInt("AppliedAmplifier"))
                    || current.getDuration() > entry.getInt("MaximumDuration")) continue;
            victim.removeEffect(type);
            if (entry.contains("Previous", Tag.TAG_COMPOUND)) {
                var previous = MobEffectInstance.load(entry.getCompound("Previous"));
                if (previous == null) continue;
                int remaining = previous.isInfiniteDuration() ? -1 :
                        (int) Math.max(0, previous.getDuration() - (now - entry.getLong("Started")));
                if (remaining != 0) victim.addEffect(new MobEffectInstance(type, remaining, previous.getAmplifier(),
                        previous.isAmbient(), previous.isVisible(), previous.showIcon()));
            }
        }
        if (effects.isEmpty()) victim.getPersistentData().remove(TAG);
    }
}
