package com.bich.shenron.odm;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

final class ODMTickHandler {
    private ODMTickHandler() {}

    static HookPoint getLeftHook(UUID id) { return hook(data(id), true); }
    static HookPoint getRightHook(UUID id) { return hook(data(id), false); }
    static HookPoint getLeftHook() { return hook(localData(), true); }
    static HookPoint getRightHook() { return hook(localData(), false); }
    static boolean isLocalRopeTilting() { var data = localData(); return data != null && data.ropeTilt; }
    static int getLocalOrbitDir() { var data = localData(); return data == null ? 0 : data.orbitDir; }
    static float getRemoteODMPitch(Entity entity) {
        return entity instanceof Player player && OdmItems.isAPG(OdmHarness.getGear(player).getItem()) ? 1.5F : 1;
    }

    private static RemoteHookTracker.RemoteHookData localData() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : RemoteHookTracker.getHookData(player.getId());
    }

    private static RemoteHookTracker.RemoteHookData data(UUID id) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        var player = level.getPlayerByUUID(id);
        return player == null ? null : RemoteHookTracker.getHookData(player.getId());
    }

    private static HookPoint hook(RemoteHookTracker.RemoteHookData data, boolean left) {
        return data == null ? null : left ? data.left : data.right;
    }
}
