package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Runtime channels never resume from persisted NBT or survive removal. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverUltimateLaserLifecycle {
    private LindverUltimateLaserLifecycle() { }
    @SubscribeEvent public static void beforeTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LindverEntity boss && boss.level() instanceof ServerLevel level)
            LindverUltimateLaserSystem.validate(level, boss);
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getLevel() instanceof ServerLevel)
            LindverCombatController.cancelUltimate(boss);
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getLevel() instanceof ServerLevel level) {
            LindverCombatController.cancelUltimate(boss);
            if (boss.isPhaseFiveUltimateShadow()) ShenronPhase5LindverUltimateShadow.releaseOwner(level, boss);
        }
    }
    @SubscribeEvent public static void died(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof LindverEntity boss
                && boss.level() instanceof ServerLevel) LindverCombatController.cancelUltimate(boss);
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LindverUltimateLaserSystem.levelUnloaded(level);
    }
}
