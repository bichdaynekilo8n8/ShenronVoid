package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.abyssal.SculkSpawn;
import com.bich.shenron.world.fracture.abyssal.ShriekerTotem;
import com.bich.shenron.world.fracture.abyssal.WRConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class AbyssalSquad {
    private AbyssalSquad() {}

    static Vec3 ring(Vec3 origin, Vec3 target, int slot, int attempt) {
        double bearing = Math.atan2(target.z - origin.z, target.x - origin.x);
        double a = bearing + slot * Math.TAU / 3 + attempt * 2.4;
        // Start around the signal, then fold the triangle back toward the owner in tight rooms.
        Vec3 center = target.lerp(origin, Math.min(1, (attempt / 3) * .34));
        double radius = 4.5 + .65 * (attempt % 3);
        return center.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
    }

    static Vec3 site(Warden boss, Vec3 target, int slot) {
        Vec3 source = boss.position().add(0, .7, 0);
        Vec3 aim = target.add(0, 1.4, 0);
        for (int i = 0; i < 10; i++) {
            Vec3 point = ring(boss.position(), target, slot, i);
            if (point.distanceToSqr(boss.position()) > 22 * 22) continue;
            Vec3 at = AbyssalTerrain.floor(boss.level(), point, 2, 3);
            if (at == null || at.distanceToSqr(target) > 22 * 22 || at.distanceToSqr(boss.position()) < 4) continue;
            var box = new AABB(at.x - .57, at.y, at.z - .57, at.x + .57, at.y + 1.9, at.z + .57);
            var spacing = box.inflate(.95, 0, .95);
            if (!AbyssalTerrain.dry(boss, box) || !AbyssalTerrain.loaded(boss.level(), spacing)
                    || !boss.level().noCollision(boss, box)
                    || !AbyssalTerrain.clear(boss, source, at.add(0, .7, 0))
                    || !AbyssalTerrain.sonic(boss, at.add(0, 1.4, 0), aim)) continue;
            if (boss.level().getEntities(boss, spacing, e -> e instanceof LivingEntity && e.isAlive()).isEmpty()) return at;
        }
        return null;
    }

    static void orders(Warden boss, List<Entity> children, AbyssalSenses senses, AbyssalProfile primary, long now, int phase) {
        Vec3 guard = boss.position();
        for (var e : children) if (e instanceof ShriekerTotem && e.isAlive()) { guard = e.position(); break; }
        if (primary != null && (!primary.fresh(now) || senses.resolve(primary) == null)) primary = null;
        AbyssalProfile secondary = null;
        for (var other : senses.memory.values()) {
            if (other != primary && other.fresh(now) && senses.resolve(other) != null && (secondary == null
                    || other.score(boss.position(), now) > secondary.score(boss.position(), now))) secondary = other;
        }
        if (primary == null) {
            primary = secondary;
            secondary = null;
        }

        // Orders are issued once per squad update. The encounter caps the group at twelve.
        Vec3[] reserved = null;
        int slot = 0, turret = 0;
        for (var e : children) {
            if (!e.isAlive() || e.level() != boss.level()) continue;
            if (e instanceof ShriekerTotem totem) {
                boolean other = secondary != null && (turret++ & 1) == 1;
                if (primary == null || !support(totem, other ? secondary : primary, phase, now)
                        && (secondary == null || !support(totem, other ? primary : secondary, phase, now)))
                    totem.listen(null); // Do not refresh stale evidence. Keep an already locked shot.
                continue;
            }
            if (!(e instanceof SculkSpawn minion) || slot >= 12) continue;
            if (reserved == null) reserved = new Vec3[Math.min(12, children.size())];
            int index = slot++;
            var role = role(index, phase);
            var p = secondary != null && (index == 1 || index % 6 == 3) ? secondary : primary;
            Vec3 to = p == null ? guard : p.last;
            Vec3 lead = role == SculkSpawn.Role.BLOCKER && p != null
                    ? p.forecast(12, phase, now, WRConfig.prediction.get()) : to;
            Vec3 point = formation(index, phase, boss.position(), guard, to, lead,
                    minion.distanceToSqr(to) < 9, p != null);
            Vec3 goal = reserve(minion, point, reserved, index);
            if (goal == null) goal = reserve(minion, guard, reserved, index);
            reserved[index] = goal == null ? minion.position() : goal;
            minion.order(role, p == null ? null : p.id, reserved[index], now);
        }
    }

    private static boolean support(ShriekerTotem totem, AbyssalProfile p, int phase, long now) {
        Vec3 core = totem.position().add(0, 1.4, 0);
        double flight = core.distanceTo(p.last) / 1.1;
        Vec3 aim = p.forecast(6 + flight, phase, now, WRConfig.prediction.get()).add(0, 1.4, 0);
        if (core.distanceToSqr(aim) > 484 || !AbyssalTerrain.sonic(totem, core, aim)) return false;
        totem.listen(aim);
        return true;
    }

    static Vec3 formation(int slot, int phase, Vec3 boss, Vec3 guard, Vec3 target, Vec3 lead,
                          boolean near, boolean fresh) {
        double angle = (slot % 6) * Math.TAU / 6;
        if (!fresh) return guard.add(Math.cos(angle) * 2.6, 0, Math.sin(angle) * 2.6);
        var line = target.subtract(boss).multiply(1, 0, 1).normalize();
        if (line.lengthSqr() < .01) line = new Vec3(1, 0, 0);
        Vec3 side = new Vec3(-line.z, 0, line.x).scale(slot % 2 == 0 ? 1 : -1);
        return switch (role(slot, phase)) {
            case HUNTER -> target.subtract(line.scale(1.15)).add(side.scale(.72));
            case FLANKER -> target.add(side.scale(near ? 1.45 : 3.5));
            case BLOCKER -> lead.add(line.scale(1.3));
            case GUARDIAN -> guard.add(side.scale(1.9)).add(line.scale(.65));
        };
    }

    private static Vec3 reserve(SculkSpawn minion, Vec3 point, Vec3[] occupied, int index) {
        for (int i = 0; i < 4; i++) {
            double a = (index + i) * 2.4;
            Vec3 at = i == 0 ? point : point.add(Math.cos(a) * 1.55, 0, Math.sin(a) * 1.55);
            if (!available(at, occupied, index)) continue;
            Vec3 floor = AbyssalTerrain.floor(minion.level(), at, 1, 2);
            if (floor != null && AbyssalTerrain.fits(minion, floor)) return floor;
        }
        return null;
    }

    static boolean available(Vec3 candidate, Vec3[] occupied, int count) {
        for (int i = 0; i < count; i++) {
            double x = candidate.x - occupied[i].x, z = candidate.z - occupied[i].z;
            if (x * x + z * z < 1.35 * 1.35) return false;
        }
        return true;
    }

    static SculkSpawn.Role role(int index, int phase) {
        return switch (index % 6) {
            case 1, 4 -> SculkSpawn.Role.FLANKER;
            case 2 -> phase >= 2 ? SculkSpawn.Role.BLOCKER : SculkSpawn.Role.GUARDIAN;
            case 3 -> SculkSpawn.Role.GUARDIAN;
            default -> SculkSpawn.Role.HUNTER;
        };
    }
}
