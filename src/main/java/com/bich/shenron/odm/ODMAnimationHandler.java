package com.bich.shenron.odm;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;
import com.bich.shenron.odm.network.BladeAnimSyncPayload.Slash;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ODMAnimationHandler {
    private record Swing(long since, Slash slash) {}
    private static final Map<UUID, Swing> SWINGS = new HashMap<>();
    private static final Set<UUID> GUARDS = new HashSet<>();

    private ODMAnimationHandler() {}

    static boolean isTorpedoing(UUID id) {
        var player = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getPlayerByUUID(id);
        return player != null && TorpedoHitbox.isSmall(player);
    }

    static boolean isLocalTorpedoing() {
        var player = Minecraft.getInstance().player;
        return player != null && TorpedoHitbox.isSmall(player);
    }
    static long ticksSinceTorpedo(Player player) { return ODMClient.ticksSinceTorpedo(player); }

    static boolean isOdmAnimating(UUID id) {
        HookPoint l = ODMTickHandler.getLeftHook(id), r = ODMTickHandler.getRightHook(id);
        return l != null || r != null || isTorpedoing(id);
    }

    static boolean isPerching(UUID id) {
        var level = Minecraft.getInstance().level;
        if (level == null) return false;
        var player = level.getPlayerByUUID(id);
        var hooks = player == null ? null : RemoteHookTracker.getHookData(player.getId());
        return hooks != null && hooks.perching;
    }

    static void swing(LivingEntity entity, Slash action) {
        UUID id = entity.getUUID();
        switch (action) {
            case GUARD_START -> GUARDS.add(id);
            case GUARD_STOP -> GUARDS.remove(id);
            case CHARGE_STOP -> SWINGS.computeIfPresent(id, (ignored, swing) -> swing.slash.holdingCharge() ? null : swing);
            default -> {
                long now = entity.level().getGameTime();
                Swing previous = SWINGS.get(id);
                long carry = action.charged() && !action.holdingCharge() && previous != null && previous.slash.holdingCharge()
                        ? Math.clamp(now - previous.since, 0, 3) : 0;
                SWINGS.put(id, new Swing(now - carry, action));
            }
        }
    }

    static boolean guarding(UUID player) { return GUARDS.contains(player); }

    static Slash currentSlash(LivingEntity player) {
        Swing swing = SWINGS.get(player.getUUID());
        if (swing == null) return null;
        if (!swing.slash.holdingCharge() && swingAge(player) >= swing.slash.ticks()) {
            SWINGS.remove(player.getUUID());
            return null;
        }
        return swing.slash;
    }

    static boolean usesArm(LivingEntity player, Slash slash, HumanoidArm arm) {
        return arm == player.getMainArm() ? slash.usesMainHand() : slash.usesOffHand();
    }

    static float firstPersonProgress(Player player, InteractionHand hand, float partialTick, float vanilla) {
        Slash slash = currentSlash(player);
        if (slash == null) return vanilla;
        boolean main = hand == InteractionHand.MAIN_HAND;
        if (main ? !slash.usesMainHand() : !slash.usesOffHand()) return 0;
        float delay = slash.dual() && !main ? 0.65F : 0;
        float age = swingAge(player) + partialTick;
        if (slash.holdingCharge()) age = Math.min(3, age);
        return Math.clamp((age - delay) / (slash.ticks() - delay), 0, 1);
    }

    static long swingAge(LivingEntity player) {
        Swing swing = SWINGS.get(player.getUUID());
        return swing == null ? 0 : Math.max(0, player.level().getGameTime() - swing.since);
    }

    static void prune(Set<UUID> present) {
        SWINGS.keySet().retainAll(present);
        GUARDS.retainAll(present);
    }

    static void clear() {
        SWINGS.clear();
        GUARDS.clear();
    }
}
