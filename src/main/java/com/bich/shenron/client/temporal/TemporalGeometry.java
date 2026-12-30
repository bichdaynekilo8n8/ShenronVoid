package com.bich.shenron.client.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.client.renderer.SkillMeshes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.List;

import static com.bich.shenron.client.renderer.SkillMeshes.*;

/** Domain borders follow the clipped footprint. Dominion moves with the caster. */
final class TemporalGeometry {
    static void domain(TemporalDomainFootprint area, double charge, double age, double closing, boolean near) {
        double fade = (1 - closing) * (.22 + .78 * charge);
        double clock = age < 0 ? charge * 40 : age;
        // Preserve the arena-clipped perimeter. Each edge references the same authored border asset.
        for (int i = 0; i < area.edges.size(); i++) {
            if (!area.visible(i)) continue;
            var edge = area.edges.get(i);
            Vec3 a = area.origin.add(edge.a().raised(.12)), b = area.origin.add(edge.b().raised(.12));
            SkillMeshes.beam(Asset.BEAM_PLASMA, edge, a, b, .16, fade * .85, clock, Priority.CUE);
        }
        for (var pillar : area.pillars) {
            Vec3 p = area.origin.add(pillar.base().raised(.15));
            SkillMeshes.beam(Asset.LASER_COLUMN, pillar, p, p.add(0, 13 * fade, 0), .12, .75 * fade, clock, Priority.BODY);
        }
        if (near) for (var trace : area.traces) {
            for (int i = 1; i < trace.size(); i++)
                SkillMeshes.beam(Asset.ABSORPTION_FLOW, trace.get(i), area.origin.add(trace.get(i-1).raised(.09)),
                        area.origin.add(trace.get(i).raised(.09)), .067, fade * .45, clock, Priority.DECORATION);
        }
    }

    static void field(Object owner, Vec3 center, double age, double closing) {
        double fade = 1 - closing, radius = TemporalClock.RADIUS * (1 - closing * closing);
        SkillMeshes.ground(Asset.DOMINION_CLOCK, owner, center.add(0, .12, 0), radius, radius, .82 * fade, age, Priority.CUE);
        SkillMeshes.model(Asset.DOMAIN_WALL, owner, center, FORWARD, radius, 2 * fade, radius, .42 * fade, age, Priority.BODY);
    }

    private record Echo(Vec3 from, Vec3 to, long tick) {}
    private static final ArrayDeque<Echo> ECHOES = new ArrayDeque<>();

    static void clear() { ECHOES.clear(); }

    static void sample(ClientLevel level, Player viewer, List<ShenronBossEntity> fields, long tick) {
        while (!ECHOES.isEmpty() && tick - ECHOES.getFirst().tick > 8) ECHOES.removeFirst();
        if (fields.isEmpty() || (tick & 1) != 0) return;
        for (var actor : level.entitiesForRendering()) {
            if (ECHOES.size() >= 96) break;
            if (actor == viewer || actor instanceof ShenronBossEntity || actor.isInvisible()
                    || actor.distanceToSqr(viewer) > 48*48 || !TemporalDominion.slowed(actor)) continue;
            Vec3 end = actor.getBoundingBox().getCenter();
            Vec3 start = end.subtract(actor.getDeltaMovement().scale(2));
            if (end.distanceToSqr(start) > .01) ECHOES.addLast(new Echo(start, end, tick));
        }
    }

    static void render(long tick, float partial, Frustum frustum) {
        for (var echo : ECHOES) {
            double fade = 1 - (tick + partial - echo.tick) / 8;
            if (fade > 0 && frustum.isVisible(new AABB(echo.from, echo.to).inflate(.1)))
                SkillMeshes.beam(Asset.ABSORPTION_FLOW, echo, echo.from, echo.to, .046, .48 * fade, tick, Priority.DECORATION);
        }
    }
}
