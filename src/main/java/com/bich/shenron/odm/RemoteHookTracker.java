package com.bich.shenron.odm;

import com.bich.shenron.odm.network.ODMHookSyncPayload;
import com.bich.shenron.odm.network.ODMHookSyncPayload.Phase;
import com.bich.shenron.odm.network.ODMHookSyncPayload.Wire;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

public final class RemoteHookTracker {
    private static final Map<Integer, RemoteHookData> HOOKS = new HashMap<>();

    private RemoteHookTracker() {}

    static long time() {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getGameTime();
    }

    static void updateFromPayload(ODMHookSyncPayload packet) {
        long now = time();
        RemoteHookData data = HOOKS.computeIfAbsent(packet.playerId(), id -> new RemoteHookData());
        data.left = update(packet.left(), data.left, now);
        data.right = update(packet.right(), data.right, now);
        data.leftActive = data.left != null;
        data.rightActive = data.right != null;
        data.leftExtending = data.leftActive && data.left.isExtending;
        data.rightExtending = data.rightActive && data.right.isExtending;
        data.leftRetracting = data.leftActive && data.left.isRetracting;
        data.rightRetracting = data.rightActive && data.right.isRetracting;
        data.leftPosition = packet.left().anchor();
        data.rightPosition = packet.right().anchor();
        data.lastSyncTick = now;
        data.isBoosting = packet.isBoosting();
        data.gasPressure = packet.gasPressure();
        data.ropeTilt = packet.ropeTilt();
        data.orbitDir = packet.orbitDir();
        data.climbing = packet.climbing();
        data.perching = packet.perching();
        data.flying = packet.flying();
        data.guarding = packet.guarding();
        data.reeling = packet.reeling();
        data.thrust = packet.thrust();
        data.maneuver = packet.maneuver();
    }

    private static HookPoint update(Wire wire, HookPoint previous, long now) {
        return wire.phase() == Phase.IDLE ? null : new HookPoint(wire, previous, now);
    }

    public static RemoteHookData getHookData(int id) { return HOOKS.get(id); }
    public static Map<Integer, RemoteHookData> getAllHooks() { return HOOKS; }
    public static void removePlayer(int id) { HOOKS.remove(id); }
    public static void clear() { HOOKS.clear(); }

    public static final class RemoteHookData {
        HookPoint left, right;
        Vec3 previousBend = Vec3.ZERO, bend = Vec3.ZERO;
        long lastSyncTick;
        public boolean leftActive, rightActive, leftExtending, rightExtending, leftRetracting, rightRetracting;
        public Vec3 leftPosition = Vec3.ZERO, rightPosition = Vec3.ZERO;
        public boolean isBoosting, ropeTilt, climbing, perching, flying, guarding, reeling;
        public float gasPressure;
        public int orbitDir;
        Vec3 thrust = Vec3.ZERO;
        int maneuver;

        public Vec3 getLeftCurrentPosition() { return left == null ? Vec3.ZERO : left.getCurrentPosition(); }
        public Vec3 getRightCurrentPosition() { return right == null ? Vec3.ZERO : right.getCurrentPosition(); }
    }
}
