package com.bich.shenron.reborn.monster.ai;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Deadlines, not delayed tasks. Separate beam warnings from committed physical impacts. */
public final class HazardCoordinator {
    private static final class Window {
        long last = -100, ccUntil, rain = -100, orb = -100, main = -100, lastOrb = -200, lastRain = -200;
        Action lastKind;
    }
    private record Area(net.minecraft.world.phys.Vec3 center,double radius,long from,long end) {}
    private Area active;
    private final LinkedHashMap<UUID, Window> windows = new LinkedHashMap<>(64, .75f, true);

    boolean reserveArea(net.minecraft.world.phys.Vec3 center,double radius,long from,long end) {
        if (active!=null && from<=active.end) return false;
        active=new Area(center,radius,from,end);
        return true;
    }

    boolean areaFree(net.minecraft.world.phys.Vec3 point,double radius,long tick) {
        return active==null || tick<active.from || tick>active.end
                || point.subtract(active.center).horizontalDistanceSqr()>Math.pow(active.radius+radius,2);
    }

    void clearArea() { active=null; }
    void clear() { active=null; windows.clear(); }

    private Window of(UUID id) {
        Window w = windows.get(id);
        if (w == null) {
            if (windows.size() >= CombatMemory.CAP) windows.pollFirstEntry();
            windows.put(id, w = new Window());
        }
        return w;
    }

    boolean open(UUID id, Action a, long impact) {
        Window w = of(id);
        return impact >= w.ccUntil && impact - w.last >= 9
                && separated(w, a, impact);
    }

    private static boolean separated(Window w, Action action, long impact) {
        return (action == Action.RAIN || Math.abs(w.rain - impact) >= 13)
                && (action == Action.ORB || Math.abs(w.orb - impact) >= 13)
                && (action.lane != Action.Lane.SUPPORT || Math.abs(w.main - impact) >= 13);
    }

    void reserve(UUID id, Action a, long impact) {
        Window w = of(id);
        if (a == Action.ORB) w.lastOrb = w.orb = impact;
        else if (a == Action.RAIN) w.lastRain = w.rain = impact;
        else w.main = impact;
    }

    void cancel(UUID id) {
        Window w = windows.get(id);
        if (w != null) w.main = -100;
    }

    double recent(UUID id, Action a, long now) {
        Window w = of(id);
        return Math.max(0, 1 - (now - (a == Action.ORB ? w.lastOrb : w.lastRain)) / 130.0);
    }

    boolean claim(UUID id, Action a, long now) {
        Window w = of(id);
        int gap = a == w.lastKind && (a==Action.PLASMA || a==Action.VOID_STRAFING_RUN)?5:9;
        if (now - w.last < gap || now < w.ccUntil || !separated(w, a, now)) return false;
        w.last = now;
        w.lastKind = a;
        if (a == Action.RAPT) w.ccUntil = now + 48;
        if (a == Action.GALE || a.melee() || a == Action.FRACAS || a==Action.ECLIPSE_DIVE) w.ccUntil = now + 15;
        return true;
    }

    boolean protectedAt(UUID id, long now) {
        var w = windows.get(id);
        return w != null && (now < w.ccUntil || now - w.last < 9);
    }
}
