package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Run AFTER the combat systems: they move with setPos and then zero velocity. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverWingAnimationSystem {
    private LindverWingAnimationSystem() { }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterCombat(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity boss)) return;
        if (boss.level() instanceof ServerLevel) boss.refreshWingAnimation();
        else boss.refreshClientWingAnimation();
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getLevel() instanceof ServerLevel)
            boss.resetWingAnimation();
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getLevel() instanceof ServerLevel)
            boss.resetWingAnimation();
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof LindverEntity boss
                && boss.level() instanceof ServerLevel) boss.resetWingAnimation();
    }
}
