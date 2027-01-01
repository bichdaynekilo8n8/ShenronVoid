package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Skill 1-4 only: no delayed replay or invisible caster after an unload/reload. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverEarlySkillLifecycle {
    private LindverEarlySkillLifecycle() {}

    /** Read-only chunk guard: a skill must never force-load terrain along its ray. */
    public static boolean loaded(ServerLevel level, net.minecraft.world.phys.Vec3 from,
                                 net.minecraft.world.phys.Vec3 to, double margin) {
        if (!LindverEarlySkillRules.validVector(from.x, from.y, from.z)
                || !LindverEarlySkillRules.validVector(to.x, to.y, to.z)
                || Math.abs(from.x) > 29999984D || Math.abs(from.z) > 29999984D
                || Math.abs(to.x) > 29999984D || Math.abs(to.z) > 29999984D
                || from.y < level.getMinBuildHeight() || from.y >= level.getMaxBuildHeight()
                || to.y < level.getMinBuildHeight() || to.y >= level.getMaxBuildHeight()) return false;
        int minX = net.minecraft.util.Mth.floor(Math.min(from.x, to.x) - margin) >> 4;
        int maxX = net.minecraft.util.Mth.floor(Math.max(from.x, to.x) + margin) >> 4;
        int minZ = net.minecraft.util.Mth.floor(Math.min(from.z, to.z) - margin) >> 4;
        int maxZ = net.minecraft.util.Mth.floor(Math.max(from.z, to.z) + margin) >> 4;
        if (maxX - minX > 8 || maxZ - minZ > 8) return false;
        for (int x = minX; x <= maxX; x++)
            for (int z = minZ; z <= maxZ; z++)
                if (!ChunkAvailability.hasChunk(level, new net.minecraft.core.BlockPos(x << 4, 0, z << 4))) return false;
        return true;
    }

    @SubscribeEvent
    public static void beforeTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LindverEntity boss
                && boss.level() instanceof ServerLevel level && boss.isAlive())
            LindverCombatController.validateEarlyCast(level, boss);
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getLevel() instanceof ServerLevel level)
            LindverCombatController.cancelEarlySkills(level, boss);
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LindverEntity boss && event.getLevel() instanceof ServerLevel level)
            LindverCombatController.cancelEarlySkills(level, boss);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof LindverEntity boss
                && boss.level() instanceof ServerLevel level) {
            LindverCombatController.cancelEarlySkills(level, boss);
            LindverPowerBuffSystem.clear(boss);
        }
    }
}
