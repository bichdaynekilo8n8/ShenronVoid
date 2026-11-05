package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Defense-in-depth cho cac mod can thiep sau tick hoac tai buoc invulnerability.
 * Entity van tu bao ve trong hurt()/setHealth(); handler nay la lop cuoi cua bus.
 */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronIntegrityHandler {
    private ShenronIntegrityHandler() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onInvulnerabilityCheck(EntityInvulnerabilityCheckEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss
                && (boss.isPhase5Mirror() || boss.isAnnihilationCharging()
                || ShenronDamageRules.isImmuneDamage(event.getSource()))) {
            event.setInvulnerable(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterBossTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof ShenronBossEntity boss
                && !boss.level().isClientSide) {
            boss.enforceCombatIntegrity();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBossJoinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss
                && !event.getLevel().isClientSide) {
            boss.enforceCombatIntegrity();
        }
    }

    @SubscribeEvent
    public static void onBossLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss
                && !event.getLevel().isClientSide) {
            ShenronPhase5AbsoluteAnnihilation.onLeave(boss);
            boss.releaseChunkTicketsOnUnload();
        }
    }
}
