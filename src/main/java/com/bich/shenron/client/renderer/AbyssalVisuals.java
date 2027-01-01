package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.AbyssalCues;
import com.bich.shenron.world.fracture.AbyssalTiming;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.bich.shenron.world.fracture.abyssal.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;

import java.util.WeakHashMap;

import static com.bich.shenron.client.renderer.GuardianCombatVfx.*;
import static com.bich.shenron.world.fracture.AbyssalCombat.*;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.HEAD;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.LEFT_HAND;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.LEFT_HORN;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.RIGHT_HAND;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class AbyssalVisuals {
    static final int TEAL = 0x008d91, CYAN = 0x00f5e1, CORE = 0xd1ffff;

    private record Enclosure(long until, Vec3[] edges) {}
    private static final WeakHashMap<LeapMarker, Enclosure> ENCLOSURES = new WeakHashMap<>();

    private AbyssalVisuals() {}

    static void clear() { ENCLOSURES.clear(); }

    static int color(int phase) { return phase >= 3 ? CORE : phase == 2 ? CYAN : TEAL; }

    private static Vec3 socket(Warden boss, AbyssalCues.Anchor anchor) {
        return GuardianAwakeningVfx.abyssalPoint(boss, anchor.ordinal(), 1);
    }

    static void tick(ClientLevel level, Warden boss, long now) {
        var combat = GuardianAppearance.combat(boss);
        long appearance = GuardianAppearance.started(boss);
        Vec3 heart = socket(boss, AbyssalCues.Anchor.HEART);
        Vec3 feet = boss.position().add(0, .048, 0);
        if (boss.isDeadOrDying()) {
            point(level, ABYSSAL + "dissolve", boss, appearance, 40, heart.add(0, .024 * boss.deathTime, 0),
                    1.6, .68 * (1 - smooth(boss.deathTime, 12, 95)));
            return;
        }
        if (now - appearance < GuardianAwakening.DURATION) return;
        int state = combat.abyssalState(), phase = Math.clamp(combat.phase(), 1, 3);
        long cast = combat.tick();
        long beat = GuardianAppearance.beat(boss);
        double pulse = beat < 0 ? 0 : 1 - smooth(now - beat, 0, 9);
        double aura = CovenantClientConfig.REALITY_EFFECTS.get() ? CovenantClientConfig.GUARDIAN_AURA.get() : 0;
        if (!boss.isInvisible()) {
            point(level, ABYSSAL + "breath", boss, appearance, 41, heart, .84 + .17 * phase,
                    (.17 + .072 * phase + .17 * pulse) * aura);
            if (pulse > .07)
                CinematicLights.fx(boss, "abyssal_heartbeat", heart, color(phase), .21 * pulse * aura, 5 + phase);
        }
        var timeline = AbyssalTiming.timeline(state, phase);
        double age = now - cast;
        if (age < 0 || age >= timeline.duration()) return;
        var hud = GuardianAppearance.abyssalHud(boss);
        int cue = hud != null && hud.actionStart() == cast ? hud.cue() : 0;
        var design = AbyssalCues.design(state);
        Vec3 focus = GuardianAppearance.abyssalVisualAim(boss);
        double charge = AbyssalCues.charge(state, phase, age, cue);
        double recoil = AbyssalCues.recoil(state, phase, age, cue);
        double gain = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .65 : .96;
        boolean active = age >= timeline.release() && age < timeline.activeEnd();
        if (design != null && charge > .035 && !boss.isInvisible()) {
            var source = socket(boss, design.anchor());
            point(level, ABYSSAL + "core", boss, cast, state * 16, source, .27 + .66 * charge, gain * charge);
        }
        if (focus != null && switch (state) {
            case SPIKES, FISSURE, ENCLOSURE, GRASP, LEAP -> age < timeline.release();
            default -> false;
        }) point(level, ABYSSAL + "warning", boss, cast, state * 16 + 1, focus.add(0, .04, 0),
                state == ENCLOSURE ? 6 : state == LEAP ? 4.5 : 1.1, gain * (.31 + .49 * charge));

        switch (state) {
            case SWIPE, REND -> {
                if (age >= timeline.release() - 3 && age < timeline.activeEnd() + 2) {
                    boolean left = state == SWIPE ? age >= AbyssalCues.beat(state, phase, 1) - 3 : cue >= 2;
                    var claw = socket(boss, left ? LEFT_HAND : RIGHT_HAND);
                    point(level, ABYSSAL + "trail", boss, cast, state * 16 + (left ? 2 : 3), claw,
                            state == REND ? .61 : .39, gain * (.42 + .5 * recoil));
                }
            }
            case SEIZE -> {
                if (active && focus != null) {
                    beam(level, ABYSSAL + "thread", boss, cast, state * 16 + 3, socket(boss, RIGHT_HAND), focus, .24, .91);
                    point(level, ABYSSAL + "breath", boss, cast, state * 16 + 4, focus, .73, .62);
                }
            }
            case SLAM, LEAP_LAND, EMERGE_ATTACK, PHASE_ROAR -> {
                if (recoil > .03)
                    point(level, ABYSSAL + "breath", boss, cast, state * 16 + 4,
                            state == PHASE_ROAR ? heart : feet, 1.32 + recoil, recoil * gain);
            }
            case ROAR -> {
                point(level, ABYSSAL + "breath", boss, cast, state * 16 + 3, heart, 1.45, gain * Math.max(charge * .5, recoil));
            }
            case SONIC -> {
                if (focus != null && age < timeline.release())
                    beam(level, ABYSSAL + "thread", boss, cast, state * 16 + 2, heart, focus.add(0, 1.45, 0),
                            .095 + charge * .07, .44 * charge);
            }
            case LEAP -> {
                if (active && !boss.onGround())
                    point(level, ABYSSAL + "trail", boss, cast, state * 16 + 3, heart, .9, .8);
            }
            case BURROW -> {
                point(level, ABYSSAL + "dissolve", boss, cast, state * 16 + 3, feet,
                        1.25, gain * smooth(age, 2, 13) * (1 - smooth(age, timeline.release(), timeline.release() + 10)));
            }
            case ECHO -> {
                if (active) {
                    point(level, ABYSSAL + "breath", boss, cast, state * 16 + 3, socket(boss, LEFT_HORN),
                            .59 + .26 * Math.sin(age * .37), .62 * gain);
                    if (rich(boss)) point(level, ABYSSAL + "echo", boss, cast, state * 16 + 4,
                            boss.position().subtract(boss.getLookAngle().scale(1.65)).add(0, 1.33, 0), 1.75,
                            .53 * (1 - smooth(age, timeline.release() + 8, timeline.activeEnd())));
                }
            }
            case HARVEST -> {
                if (active && rich(boss))
                    for (int i = 0; i < 2; i++) {
                        double orbit = age * .25 + i * Math.PI;
                        Vec3 wisp = heart.add(1.6 * Math.cos(orbit), -.66, 1.6 * Math.sin(orbit));
                        beam(level, ABYSSAL + "thread", boss, cast, state * 16 + 3 + i, wisp, heart, .2, .76 * gain);
                    }
            }
            case BEAM -> {
                if (combat.from().distanceToSqr(combat.to()) > .01) {
                    var origin = combat.from();
                    var end = combat.to();
                    var axis = end.subtract(origin).normalize();
                    beam(level, ABYSSAL + (active ? "beam" : "thread"), boss, cast, state * 16 + 3,
                            active ? origin.add(axis.scale(.8)) : origin, end, active ? combat.attack().beamRadius() : .085,
                            gain * (active ? .94 : .54));
                    if (active) point(level, ABYSSAL + "core", boss, cast, state * 16 + 4, end, .55, .61);
                }
            }
            case CASCADE -> {
                if (combat.range() > 0)
                    beam(level, ABYSSAL + "beam", boss, cast, state * 16 + 3, combat.from(), combat.to(), .44, .91);
            }
            case HEART -> {
                double gather = smooth(age, 9, 65) * (1 - smooth(age, 107, 120));
                point(level, ABYSSAL + "breath", boss, cast, state * 16 + 4, heart, 1.8 + .6 * gather, .82 * gain * gather);
                if (rich(boss)) for (int i = 0; i < 3; i++) {
                    double orbit = age * .1 + (i * Math.TAU / 3);
                    var end = heart.add(3.2 * Math.cos(orbit), -.85 + i * .58, 3.2 * Math.sin(orbit));
                    beam(level, ABYSSAL + "thread", boss, cast, state * 16 + 5 + i, end, heart, .28, .71 * gather);
                }
            }
            case STAGGER -> point(level, ABYSSAL + "dissolve", boss, cast, state * 16 + 4,
                    socket(boss, HEAD), .8, .61 * (1 - smooth(age, 12, 45)));
            default -> { /* World entities carry the individual spike, grasp, totem and barrage lanes. */ }
        }
        if (design == null) return;
        if (age >= timeline.release() && age <= timeline.release() + 1 && (state == ROAR
                || state == BEAM || state == HEART || state == PHASE_ROAR))
            release(ABYSSAL, boss, cast, heart, .56, .86 + .09 * phase);
        for (int i = 0; i < design.beats(); i++) {
            int marker = AbyssalCues.beat(state, phase, i);
            if (marker < 0 || age < marker || age > marker + 2 || !AbyssalCues.confirmed(state, i, cue)) continue;
            String art = switch (design.shape()) {
                case BREAK, PRESSURE -> "pressure";
                case CLAW, SONIC, SPORES, BIND, SOUL, LINK -> "rupture";
            };
            var at = design.shape() == AbyssalCues.Shape.BREAK ? feet : socket(boss, design.anchor());
            if (state != LEAP_LAND && state != FISSURE && state != ENCLOSURE)
                burst(level, ABYSSAL + art, boss, cast, state * 16 + 9 + i, cast + marker, at, design.extent() * .59, gain);
        }
    }

    static void child(ClientLevel level, FxEntity child, long now) {
        var at = child.position();
        double alpha = child.getAlpha(1);
        switch (child) {
            case SonicWave wave -> {
                point(level, ABYSSAL + "trail", child, 0, 0, at, wave.bladeShape() ? .38 : .75, alpha * .89);
                var direction = Vec3.directionFromRotation(wave.getFxPitch(), wave.getYRot());
                beam(level, ABYSSAL + (wave.bladeShape() ? "blade" : "beam"), child, 0, 1,
                        at.subtract(direction.scale(.81)), at, wave.bladeShape() ? .95 : .72, alpha);
            }
            case SoulOrb orb -> {
                point(level, ABYSSAL + "core", orb, 0, 0, at, orb.isLaunched() ? .33 : .51, alpha);
                if (rich(orb)) {
                    point(level, ABYSSAL + "trail", orb, 0, 1, at, .31, alpha);
                    if (!orb.isLaunched() && level.getEntity(orb.visualOwnerId()) instanceof Warden boss)
                        beam(level, ABYSSAL + "thread", orb, 0, 2, at, socket(boss, AbyssalCues.Anchor.HEART), .13, .55 * alpha);
                }
            }
            case EchoPulse ignored -> {
                point(level, ABYSSAL + "warning", child, 0, 1, at.add(0,.05,0), child.getScaleXZ(), .59 * alpha);
            }
            case LeapMarker marker -> {
                if (marker.gaps() == 0) {
                    point(level, ABYSSAL + "warning", marker, 0, 1, at.add(0,.042,0), marker.getScaleXZ(), .85 * alpha);
                } else if (marker.tickCount < 38) {
                    var ring = ENCLOSURES.get(marker);
                    if (ring == null || now >= ring.until()) {
                        var edges = new Vec3[16];
                        for (int i = 0; i < edges.length; i++) {
                            if ((marker.gaps() & (1 << i)) != 0) continue;
                            double angle = Math.TAU * i / edges.length;
                            var edge = at.add(Math.cos(angle) * 6, 0, Math.sin(angle) * 6);
                            edges[i] = com.bich.shenron.world.fracture.AbyssalTerrain.surface(marker, at, edge);
                        }
                        ring = new Enclosure(now + 12, edges);
                        ENCLOSURES.put(marker, ring);
                    }
                    for (int i = 0; i < ring.edges().length; i++) {
                        var floor = ring.edges()[i];
                        if (floor != null)
                            point(level, ABYSSAL + "warning", marker, 0, 2 + i, floor.add(0,.04,0), .91, .85 * alpha);
                    }
                }
            }
            case SculkHand hand -> {
                point(level, ABYSSAL + "warning", hand, 0, 1, at.add(0,.05,0), 1.43, .81 * alpha);
                if (level.getEntity(hand.visualGripId()) instanceof net.minecraft.world.entity.LivingEntity victim && victim.isAlive()) {
                    var locked = victim.getBoundingBox().getCenter();
                    beam(level, ABYSSAL + "thread", hand, 0, 2, at.add(0, .33, 0), locked, .26, .9);
                    point(level, ABYSSAL + "breath", hand, 0, 3, locked, .71, .72);
                }
            }
            case SculkMound ignored -> point(level, ABYSSAL + "dissolve", child, 0, 1, at.add(0,.28,0), 1.27, .79 * alpha);
            case Shockwave ignored -> point(level, ABYSSAL + "warning", child, 0, 1, at.add(0,.06,0), child.getScaleXZ(), .55 * alpha);
            default -> { }
        }
    }

    static void spike(ClientLevel level, SculkSpike spike, long now) {
        long eruption = spike.eruptionTick();
        var at = spike.position().add(0,.045,0);
        if (eruption < 0) {
            point(level, ABYSSAL + "warning", spike, 0, 0, at, 1.05, .79);
            return;
        }
        long age = now - eruption;
        if (age >= 0 && age <= 2)
            burst(level, ABYSSAL + "rupture", spike, 0, 1, spike.eruptionTick(), at, .85, .86);
    }

    static void totem(ClientLevel level, ShriekerTotem totem, long now) {
        long charge = totem.chargeTick();
        var at = totem.position().add(0, .78, 0);
        double pulse = charge < 0 || now < charge ? 0 : 1 - smooth(now-charge, 2, 22);
        point(level, ABYSSAL + "warning", totem, 0, 0, totem.position().add(0,.04,0), 1.12, .44 + .37 * pulse);
        point(level, ABYSSAL + "core", totem, 0, 1, at, .31 + .43 * pulse, .46 + .43 * pulse);
        if (pulse > .14 && totem.visualOwner(level) instanceof Warden boss)
            beam(level, ABYSSAL + "thread", totem, 0, 2, at, socket(boss, AbyssalCues.Anchor.HEART), .21, pulse * .7);
    }
}
