package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid=ShenronMod.MODID)
public final class LindverLateSkillLifecycle {
    private LindverLateSkillLifecycle() {}
    @SubscribeEvent public static void beforeTick(EntityTickEvent.Pre event) {
        if(event.getEntity() instanceof LindverEntity boss&&boss.level() instanceof ServerLevel level&&boss.isAlive())
            LindverCombatController.validateLateCast(level,boss);
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level))return;
        if(event.getEntity() instanceof LindverEntity boss)LindverCombatController.cancelLateSkills(level,boss);
        if(event.getEntity() instanceof LivingEntity living)LindverImpaleSystem.clearVictimOnLoad(living);
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level))return;
        if(event.getEntity() instanceof LindverEntity boss)LindverCombatController.cancelLateSkills(level,boss);
        if(event.getEntity() instanceof LivingEntity living)LindverImpaleSystem.victimRemoved(level,living);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void died(LivingDeathEvent event) {
        if(!event.isCanceled()&&event.getEntity() instanceof LindverEntity boss&&boss.level() instanceof ServerLevel level)
            LindverCombatController.cancelLateSkills(level,boss);
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel level)LindverAerialAssaultSystem.levelUnloaded(level);
    }
}
