package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Server-authoritative stun: movement, attacks, item use and interactions are locked. */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronStunHandler {
    private static final String STUN_TICKS = "ShenronStunTicks";
    private static final String STUN_STRENGTH = "ShenronStunStrength";
    private static final String STUN_X = "ShenronStunAnchorX";
    private static final String STUN_Y = "ShenronStunAnchorY";
    private static final String STUN_Z = "ShenronStunAnchorZ";
    private static final String ALTAR = "ShenronStunAltar";

    private ShenronStunHandler() {}

    public static void stun(LivingEntity caster, LivingEntity victim, int ticks, int strength) {
        var owner = com.bich.shenron.world.altar.AltarEncounter.owner(caster);
        if (owner != null) {
            if (!com.bich.shenron.world.altar.AltarEncounter.affects(caster, victim)) return;
            victim.getPersistentData().putUUID(ALTAR, owner);
        }
        stun(victim, ticks, strength);
    }

    public static void stun(LivingEntity victim, int ticks, int strength) {
        if (victim.level().isClientSide || ticks <= 0 || !victim.isAlive()) return;
        if (victim instanceof ShenronBossEntity) return;

        int currentTicks = victim.getPersistentData().getInt(STUN_TICKS);
        if (currentTicks <= 0) {
            victim.getPersistentData().putDouble(STUN_X, victim.getX());
            victim.getPersistentData().putDouble(STUN_Y, victim.getY());
            victim.getPersistentData().putDouble(STUN_Z, victim.getZ());
        }
        victim.getPersistentData().putInt(STUN_TICKS, Math.max(currentTicks, ticks));
        victim.getPersistentData().putInt(STUN_STRENGTH,
                Math.max(victim.getPersistentData().getInt(STUN_STRENGTH), strength));
        lockVictim(victim);
        if (victim instanceof LindverEntity lindver && LindverUltimateLaserSystem.isActive(lindver)) {
            LindverCombatController.cancelUltimate(lindver);
            if (lindver.isPhaseFiveUltimateShadow() && lindver.level() instanceof ServerLevel level)
                ShenronPhase5LindverUltimateShadow.dissolve(level, lindver);
        }
    }

    /** Move a pinned target without fighting the shared stun anchor. */
    public static void moveStunnedAnchor(LivingEntity victim, Vec3 anchor) {
        if (victim == null || victim.level().isClientSide
                || victim instanceof ShenronBossEntity || !isStunned(victim) || !victim.isAlive()) return;
        victim.getPersistentData().putDouble(STUN_X, anchor.x);
        victim.getPersistentData().putDouble(STUN_Y, anchor.y);
        victim.getPersistentData().putDouble(STUN_Z, anchor.z);
        lockVictim(victim);
    }

    public static boolean isStunned(LivingEntity victim) {
        if (victim instanceof ShenronBossEntity boss) return boss.restorationStunned();
        if (victim != null && !victim.level().isClientSide && victim.getPersistentData().hasUUID(ALTAR)
                && !com.bich.shenron.world.altar.AltarEncounter.activeFor(victim, victim.getPersistentData().getUUID(ALTAR))) {
            clearStun(victim);
            return false;
        }
        return victim != null && victim.getPersistentData().getInt(STUN_TICKS) > 0;
    }

    /** Explicit cinematic release so the final shockwave is not canceled by the anchor. */
    public static void release(LivingEntity victim) {
        if (victim != null && !victim.level().isClientSide) clearStun(victim);
    }

    @SubscribeEvent
    public static void onEntityTickPre(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity victim
                && !(victim instanceof ShenronBossEntity) && !victim.level().isClientSide && isStunned(victim)) {
            lockVictim(victim);
        }
    }

    @SubscribeEvent
    public static void onEntityTickPost(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity victim)
                || victim instanceof ShenronBossEntity || victim.level().isClientSide || !isStunned(victim)) return;

        lockVictim(victim);
        int remaining = victim.getPersistentData().getInt(STUN_TICKS) - 1;
        if (remaining > 0 && victim.isAlive()) {
            victim.getPersistentData().putInt(STUN_TICKS, remaining);
        } else {
            clearStun(victim);
        }
    }

    /** A stunned attacker cannot deal melee, projectile-attributed or spell damage. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOutgoingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof LivingEntity attacker
                && (isStunned(attacker) || DivineSuppression.hard(attacker) && event.getSource().getDirectEntity() == attacker)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUseItem(LivingEntityUseItemEvent.Start event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteractEntity(PlayerInteractEvent.EntityInteract event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteractEntitySpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isStunned(event.getEntity()) || DivineSuppression.hard(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBreakBlock(BlockEvent.BreakEvent event) {
        if (isStunned(event.getPlayer()) || DivineSuppression.hard(event.getPlayer())) event.setCanceled(true);
    }

    private static void lockVictim(LivingEntity victim) {
        if (victim instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.getMoveControl().setWantedPosition(
                    victim.getX(), victim.getY(), victim.getZ(), 0.0D);
        }
        if (victim.isUsingItem()) victim.stopUsingItem();

        double x = victim.getPersistentData().getDouble(STUN_X);
        double y = victim.getPersistentData().getDouble(STUN_Y);
        double z = victim.getPersistentData().getDouble(STUN_Z);
        if (victim.position().distanceToSqr(x, y, z) > 1.0E-6D) {
            victim.teleportTo(x, y, z);
        }
        victim.setDeltaMovement(Vec3.ZERO);
        victim.fallDistance = 0.0F;
        victim.hasImpulse = true;
        victim.hurtMarked = true;
    }

    private static void clearStun(LivingEntity victim) {
        victim.getPersistentData().remove(ALTAR);
        victim.getPersistentData().remove(STUN_TICKS);
        victim.getPersistentData().remove(STUN_STRENGTH);
        victim.getPersistentData().remove(STUN_X);
        victim.getPersistentData().remove(STUN_Y);
        victim.getPersistentData().remove(STUN_Z);
    }
}
