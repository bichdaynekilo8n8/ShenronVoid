package com.bich.shenron.command;

import com.bich.shenron.ShenronMod;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Per-entity debug flag. Damage calculation and hurt reactions remain untouched. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class CommandImmortality {
    public static final String FLAG = "ShenronCommandImmortal";
    private static final ThreadLocal<java.util.UUID> RESTORING = new ThreadLocal<>();
    private CommandImmortality() { }
    public static boolean enabled(LivingEntity entity) {
        return entity != null && !entity.level().isClientSide && entity.getPersistentData().getBoolean(FLAG);
    }
    public static boolean blocksHealthLoss(LivingEntity entity) {
        if (!enabled(entity) || entity.getUUID().equals(RESTORING.get())) return false;
        // Existing scripted boss endings retain their authored lifecycle.
        if (entity instanceof com.bich.shenron.entity.ShenronBossEntity boss
                && (boss.isFinalRage() || boss.isDeathCharging() || boss.isDeathLanding()
                    || boss.isDeathCinematic())) return false;
        return true;
    }
    public static void restoreState(LivingEntity entity, Runnable restore) {
        java.util.UUID previous = RESTORING.get();
        RESTORING.set(entity.getUUID());
        try { restore.run(); }
        finally { if (previous == null) RESTORING.remove(); else RESTORING.set(previous); }
    }
    public static void set(LivingEntity entity, boolean value) {
        entity.getPersistentData().putBoolean(FLAG, value);
    }
    public static void record(LivingEntity entity, float amount) {
        if (!enabled(entity) || !Float.isFinite(amount) || amount <= 0) return;
        var tag = entity.getPersistentData();
        tag.putFloat("ShenronImmortalLastDamage", amount);
        tag.putDouble("ShenronImmortalTotalDamage", tag.getDouble("ShenronImmortalTotalDamage") + amount);
        tag.putLong("ShenronImmortalHits", tag.getLong("ShenronImmortalHits") + 1);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void incoming(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!event.isCanceled() && enabled(event.getEntity()))
            event.getEntity().getPersistentData().putFloat("ShenronImmortalLastIncoming", event.getAmount());
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent.Pre event) {
        record(event.getEntity(), event.getNewDamage());
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preventTerminalDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (blocksHealthLoss(event.getEntity())) event.setCanceled(true);
    }
    public static float preserveHealth(LivingEntity entity, float requested) {
        return blocksHealthLoss(entity) && requested < entity.getHealth() ? entity.getHealth() : requested;
    }
}
