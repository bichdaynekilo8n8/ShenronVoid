package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Independent of Lindver's slowing Trauma. Vanilla synchronizes and saves the effect/stack timer. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronInjuryEffect extends MobEffect {
    public ShenronInjuryEffect() { super(MobEffectCategory.HARMFUL, 0xC04491); }

    public static void apply(LivingEntity victim) {
        apply(victim, ShenronInjuryRules.EFFECT_TICKS);
    }

    /** Reuse the same bounded stacks and incoming-damage handler for different skill durations. */
    public static void apply(LivingEntity victim, int durationTicks) {
        apply(null, victim, durationTicks);
    }

    public static void apply(LivingEntity caster, LivingEntity victim, int durationTicks) {
        if (durationTicks <= 0 || victim.level().isClientSide || !victim.isAlive()) return;
        MobEffectInstance old = victim.getEffect(ModMobEffects.INJURY);
        int next = old == null ? 0 : ShenronInjuryRules.nextAmplifier(old.getAmplifier());
        com.bich.shenron.world.altar.AltarEffects.apply(caster, victim, new MobEffectInstance(ModMobEffects.INJURY,
                durationTicks, next, false, true, true));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        MobEffectInstance injury = event.getEntity().getEffect(ModMobEffects.INJURY);
        float amount = event.getAmount();
        if (injury == null || !Float.isFinite(amount) || amount <= 0) return;
        // Once per incoming event, before armor and existing boss damage caps.
        double amplified = amount * (double) ShenronInjuryRules.receivedMultiplier(injury.getAmplifier());
        event.setAmount((float)Math.min(Float.MAX_VALUE, amplified));
    }
}
