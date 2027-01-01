package com.bich.shenron.client.renderer;

import com.bich.shenron.reborn.client.render.DragonRenderer;
import com.bich.shenron.reborn.client.render.DragonRenderer.Socket;
import com.bich.shenron.reborn.entity.SkyBeam;
import com.bich.shenron.reborn.entity.VoidOrb;
import com.bich.shenron.reborn.monster.BEDAttachments;
import com.bich.shenron.reborn.monster.DragonPhase2;
import com.bich.shenron.reborn.monster.DragonPhase3;
import com.bich.shenron.reborn.monster.DragonSkills;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAwakening;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.GuardianCombatVfx.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class EternityCombatVfx {
    private EternityCombatVfx() {}

    static void dragon(ClientLevel level, EnderDragon dragon, long now) {
        long awakening = GuardianAppearance.started(dragon);
        var state = DragonRenderer.visualAction(dragon);
        var chest = DragonRenderer.visualSocket(dragon, Socket.CHEST);
        if (dragon.dragonDeathTime > 0) {
            int age = dragon.dragonDeathTime;
            if (chest != null) {
                double rise = smooth(age, 5, 68) * (1 - smooth(age, 158, 200));
                point(level, ETERNITY + "dissolve", dragon, awakening, 30, chest, 2.8 + rise * 2.2, .72 * rise);
                beam(level, ETERNITY + "beam", dragon, awakening, 31, chest, chest.add(0, 66, 0),
                        .8, .72 * smooth(age, 95, 141) * (1 - smooth(age, 166, 200)));
            }
            return;
        }
        if (!dragon.isAlive() || awakening >= 0 && now - awakening < GuardianAwakening.DURATION) return;
        int phase = DragonPhase3.phase(dragon);
        double steady = CovenantClientConfig.REALITY_EFFECTS.get()
                ? CovenantClientConfig.GUARDIAN_AURA.get() * (.17 + phase * .08) : 0;
        if (chest != null) point(level, ETERNITY + "breath", dragon, awakening, 20, chest, 1.6 + .34 * phase, steady);

        var crystal = DragonRenderer.visualSocket(dragon, Socket.CRYSTAL);
        var healing = dragon.nearestCrystal;
        if (healing != null && healing.isAlive() && healing.level() == level && crystal != null) {
            var from = healing.position().add(0, EndCrystalRenderer.getY(healing, 1), 0);
            beam(level, ETERNITY + "thread", dragon, healing.getId(), 21, from, crystal,
                    .44, .73 + .12 * Math.sin(now * .42));
        }

        var stage = dragon.getExistingDataOrNull(BEDAttachments.PHASE2);
        if (stage != null && (DragonPhase3.inTransition(dragon) || DragonPhase2.inTransition(dragon))) {
            boolean third = DragonPhase3.inTransition(dragon);
            int duration = third ? DragonPhase3.TRANSITION : DragonPhase2.TRANSITION;
            long cast = (third ? stage.phase3End() : stage.transitionEnd()) - duration;
            long age = now - cast;
            double pressure = smooth(age, 1, duration * .56) * (1 - smooth(age, duration - 13, duration));
            point(level, ETERNITY + "core", dragon, cast, 28, chest, 1.4 + 2.5 * pressure, pressure);
            if (age >= duration - 7 && age <= duration - 5) {
                burst(level, ETERNITY + "rupture", dragon, cast, 29, cast + duration - 7, chest, 4.9, 1);
                release(ETERNITY, dragon, cast, chest, .71, third ? .78 : .99);
            }
        }

        var laser = dragon.getExistingDataOrNull(BEDAttachments.LASER);
        long cast = state == null ? awakening : state.start();
        if (laser != null && laser.stage() != 0) {
            if (laser.stage() == 1) {
                point(level, ETERNITY + "core", dragon, cast, 14, crystal == null ? laser.origin() : crystal, .89, .97);
            } else {
                beam(level, ETERNITY + "beam", dragon, cast, 15, laser.origin(), laser.end(), .64, .97);
                if (crystal != null)
                    beam(level, ETERNITY + "thread", dragon, cast, 16, crystal, laser.origin(), .27, .64);
                point(level, ETERNITY + "core", dragon, cast, 17, laser.end(), .74, .78);
            }
        }

        String action = state == null ? "" : state.action();
        double age = state == null ? 0 : now - state.start();
        var mouth = DragonRenderer.visualSocket(dragon, Socket.MOUTH);
        var left = DragonRenderer.visualSocket(dragon, Socket.LEFT_WING);
        var right = DragonRenderer.visualSocket(dragon, Socket.RIGHT_WING);
        var tail = DragonRenderer.visualSocket(dragon, Socket.TAIL);
        boolean moving = DragonRenderer.visualSpeed(dragon) > .46;
        switch (action) {
            case DragonSkills.FIREBALL, DragonSkills.PLASMA_BARRAGE -> {
                double charge = action.equals(DragonSkills.FIREBALL)
                        ? smooth(age, 5, 10) * (1 - smooth(age, 11, 15))
                        : smooth(age, 0, 19) * (1 - smooth(age, 23, 38));
                double flash = DragonRenderer.projectileFlash(dragon, now);
                point(level, ETERNITY + "core", dragon, cast, 0, mouth, .56 + .62 * Math.max(charge, flash),
                        Math.max(.82 * charge, .96 * flash));
            }
            case "attack_charge", DragonSkills.RAPT -> {
                var jaw = DragonRenderer.visualSocket(dragon, Socket.JAW);
                double power = smooth(age, 2, 8) * (1 - smooth(age, action.equals(DragonSkills.RAPT) ? 51 : 18,
                        action.equals(DragonSkills.RAPT) ? 60 : 24));
                point(level, ETERNITY + "trail", dragon, cast, 2, jaw == null ? mouth : jaw, .68, .82 * power);
                point(level, ETERNITY + "core", dragon, cast, 3, mouth, .58, .68 * power);
            }
            case DragonSkills.TAIL_SWEEP -> {
                double swing = smooth(age, 4, 12) * (1 - smooth(age, 22, 32));
                point(level, ETERNITY + "trail", dragon, cast, 4, tail, 1.04, .89 * swing);
                if (rich(dragon)) point(level, ETERNITY + "trail", dragon, cast, 11,
                        DragonRenderer.visualSocket(dragon, Socket.TAIL_MID), .59, .68 * swing);
            }
            case DragonSkills.WING_BUFFET, DragonSkills.WING_GALE -> {
                double wing = .93 * smooth(age, 2, 11) * (1 - smooth(age, action.equals(DragonSkills.WING_GALE) ? 44 : 13,
                        action.equals(DragonSkills.WING_GALE) ? 64 : 18));
                point(level, ETERNITY + "trail", dragon, cast, 5, left, 1.18, wing);
                point(level, ETERNITY + "trail", dragon, cast, 6, right, 1.18, wing);
                if (rich(dragon) && action.equals(DragonSkills.WING_GALE)) {
                    point(level, ETERNITY + "breath", dragon, cast, 7, left, 1.97, wing * .41);
                    point(level, ETERNITY + "breath", dragon, cast, 8, right, 1.97, wing * .41);
                }
            }
            case DragonSkills.FRACAS -> {
                point(level, ETERNITY + "trail", dragon, cast, 9, chest, 1.15, .78 * smooth(age, 4, 14));
            }
            case "roar", "breath" -> point(level, ETERNITY + "breath", dragon, cast, 10, mouth,
                    1.82, .76 * smooth(age, 6, 14) * (1 - smooth(age, 24, 35)));
            default -> { }
        }
        if (moving && rich(dragon) && !action.equals(DragonSkills.WING_BUFFET) && !action.equals(DragonSkills.WING_GALE)) {
            point(level, ETERNITY + "trail", dragon, awakening, 24, left, .41, .71);
            point(level, ETERNITY + "trail", dragon, awakening, 25, right, .41, .71);
        }
    }

    static void rain(ClientLevel level, SkyBeam rain, long now) {
        long impact = rain.visualImpact();
        if (impact < 0) return;
        var ground = rain.position().add(0, .035, 0);
        var sky = ground.add(0, SkyBeam.HEIGHT, 0);
        double remaining = impact - now;
        if (remaining > 0) {
            double load = 1 - Math.clamp(remaining / rain.warningTicks(), 0, 1);
            point(level, ETERNITY + "warning", rain, impact, 0, ground, rain.radius(), .56 + load * .36);
            beam(level, ETERNITY + "thread", rain, impact, 1, sky, ground, .085 + .13 * load, .42 + .3 * load);
        } else if (-remaining < SkyBeam.FADE) {
            double power = 1 - smooth(-remaining, 1, SkyBeam.FADE);
            beam(level, ETERNITY + "beam", rain, impact, 2, sky, ground, rain.radius() * .31, power);
            point(level, ETERNITY + "core", rain, impact, 3, ground, rain.radius() * .54, power);
        }
    }

    static void orb(ClientLevel level, VoidOrb orb) {
        var center = orb.center();
        double charge = Math.clamp(orb.charge(), 0, 1);
        double fire = Math.clamp(orb.beam() / (double) VoidOrb.BEAM_SHOW, 0, 1);
        point(level, ETERNITY + "core", orb, 0, 0, center, .63 + .39 * charge, .93);
        if (rich(orb)) point(level, ETERNITY + "trail", orb, 0, 1, center, .4, .69 * (1 - .55 * charge));
        if (charge <= 0 && fire <= 0) return;
        for (int i = 0; i < orb.targetCount(); i++) {
            var end = new Vec3(orb.beamEnd(i));
            beam(level, ETERNITY + (fire > 0 ? "beam" : "thread"), orb, 0, 2 + i, center, end,
                    fire > 0 ? .13 + fire * .23 : .16, fire > 0 ? fire : .22 + charge * .44);
        }
    }
}
