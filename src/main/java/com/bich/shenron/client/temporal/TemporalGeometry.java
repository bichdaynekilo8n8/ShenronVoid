package com.bich.shenron.client.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.List;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Domain borders follow the clipped footprint. Dominion moves with the caster. */
final class TemporalGeometry {
    static void domain(VertexConsumer out, PoseStack pose, TemporalDomainFootprint area, double charge,
                       double age, double closing, double seed, boolean near) {
        double fade = (1 - closing) * (.22 + .78 * charge);
        double clock = age < 0 ? charge * 40 : age;
        for (int i = 0; i < area.edges.size(); i++) {
            if (!area.visible(i)) continue;
            var edge = area.edges.get(i);
            Vec3 a = edge.a().raised(.12), b = edge.b().raised(.12);
            double phase = seed + clock * .08 + i * .18;
            double pulse = .5 + .5 * Math.cos(phase);
            double height = (1.5 + pulse * 3) * fade;
            line(out, pose, a, b, .16, color(fade * .85, 0xa2eaff));
            Vec3 c = a.add(0, height, 0), d = b.add(0, height, 0);
            int glass = color(fade * (.07 + pulse * .10), 0x778bff);
            tri(out, pose, a, b, c, glass);
            tri(out, pose, b, c, d, glass);
            if (near) line(out, pose, c, d, .036, color(.5 * fade, 0xc8edff));
            if ((i & 3) == 0) line(out, pose, a, c, .057, color(.68 * fade, 0x8ecfff));
        }
        for (var pillar : area.pillars) {
            Vec3 p = pillar.base().raised(.15);
            line(out, pose, p, p.add(0, 13 * fade, 0), .12, color(.75 * fade, 0xe4fcff));
        }
        if (near) for (var trace : area.traces) {
            for (int i = 1; i < trace.size(); i++)
                line(out, pose, trace.get(i-1).raised(.09), trace.get(i).raised(.09), .067,
                        color(fade * (.32 + .22 * Math.sin(clock * .21 - i)), 0xa7cbff));
        }
    }

    static void field(VertexConsumer out, PoseStack pose, double age, double closing, int detail, double seed) {
        double fade = 1 - closing, radius = TemporalClock.RADIUS * (1 - closing * closing);
        double phase = age * .034 + seed;
        pose.translate(0, .12, 0);
        ring(out, pose, radius, .085, detail, phase, color(.72 * fade, 0x96dfff));
        ring(out, pose, radius * .93, .035, detail, -phase, color(.54 * fade, 0xdeffff));
        for (int i = 0; i < 60; i++) {
            double angle = i * Math.TAU / 60;
            Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            boolean hour = i % 5 == 0;
            line(out, pose, radial.scale(radius * (hour ? .82 : .89)), radial.scale(radius * .97),
                    hour ? .072 : .031, color(.78 * fade, 0xc7efff));
            if (hour) {
                Vec3 base = radial.scale(radius);
                line(out, pose, base, base.add(0, fade * (2 + Math.cos(angle + phase * 4)), 0),
                        .046, color(.46 * fade, 0x969dff));
            }
        }
        for (int i = 0; i < 2; i++) {
            double angle = seed - age * (i == 0 ? .105 : .018);
            line(out, pose, Vec3.ZERO, new Vec3(Math.cos(angle), 0, Math.sin(angle))
                    .scale(radius * (i == 0 ? .78 : .54)), .079, color(.62 * fade, 0xb9fbff));
        }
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

    static void render(VertexConsumer out, PoseStack pose, Vec3 eye, long tick, float partial, Frustum frustum) {
        for (var echo : ECHOES) {
            double fade = 1 - (tick + partial - echo.tick) / 8;
            if (fade > 0 && frustum.isVisible(new AABB(echo.from, echo.to).inflate(.1)))
                line(out, pose, echo.from.subtract(eye), echo.to.subtract(eye), .046, color(.48 * fade, 0xb6ebff));
        }
    }
}
