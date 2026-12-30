package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.client.renderer.SkillMeshes.*;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** Depth-tested meshes used only by Shattered Covenant. */
final class CovenantStormRenderer {
    static final double DEATH_RIFT_HEIGHT = 20.1;

    private CovenantStormRenderer() { }

    static double darkness(double age) {
        return envelope(age, 70, 229, SILENCE, END) * .89;
    }

    static void summon(Object owner, Vec3 center, double age, Vec3 actor) {
        double open = envelope(age, RIFT, 243, 368, 449);
        sky(owner, center, age, darkness(age), open * (.86 - .28 * materialization(age)), PORTAL_HEIGHT, CAGE_SCALE);
        double energy = envelope(age, SWORD_IMPACT + 4, EMERGE + 4, LAND + 4, GRIP);
        double height = (6 + (COLUMN_HEIGHT - 6) * ShenronSwordRules.between(age, SWORD_IMPACT + 4, EMERGE + 4)) * CAGE_SCALE;
        SkillMeshes.beam(Asset.BEAM_PLASMA, new Key(owner, 1, 2), center, center.add(0, height, 0),
                Math.max(1.6 * CAGE_SCALE, ARRIVAL_DISTANCE + .84), energy, age, Priority.CUE);
        if (age >= SWORD_DROP && age < SWORD_IMPACT)
            SkillMeshes.beam(Asset.BEAM_CORE, new Key(owner, 1, 3), center.add(0, swordTipHeight(age), 0),
                    center.add(PORTAL_CENTER), .45, .72, age, Priority.BODY);
        wave(owner, 4, center, age - SWORD_IMPACT, 26, 23, .9);
        if (actor != null) {
            SkillMeshes.beam(Asset.STORM_BOLT, new Key(owner, 1, 5), center.add(PORTAL_CENTER),
                    center.add(actor), .3, energy, age, Priority.BODY);
            wave(owner, 6, center.add(actor.x, 0, actor.z), age - LAND, 26, 9, .7);
        }
    }

    static void sky(Object owner, Vec3 center, double age, double darkness, double open, double height, double scale) {
        var portal = center.add(0, height, 0);
        SkillMeshes.model(Asset.STORM_CLOUD, new Key(owner, 1, 0), portal, SkillMeshes.FORWARD,
                25 * scale, 7, 25 * scale, darkness, age, Priority.DECORATION);
        SkillMeshes.ground(Asset.SKY_RIFT, new Key(owner, 1, 1), portal,
                10 * scale * open, 10 * scale * open, open, age, Priority.BODY);
    }

    static void wave(Object owner, int slot, Vec3 center, double elapsed, int duration, double reach, double power) {
        if (elapsed < 0 || elapsed >= duration) return;
        double progress = elapsed / duration;
        double radius = reach * progress;
        SkillMeshes.ground(Asset.AWAKENING_SHOCK, new Key(owner, 1, slot), center.add(0, .1, 0),
                radius, radius, power * (1 - progress), elapsed, Priority.CUE);
    }
}
