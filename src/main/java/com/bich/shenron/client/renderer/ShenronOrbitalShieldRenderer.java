package com.bich.shenron.client.renderer;

import net.minecraft.world.phys.Vec3;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Asset.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Priority.*;

import com.bich.shenron.combat.ShenronOrbitalShieldRules;
import com.bich.shenron.combat.ShenronOrbitalShields;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

/** Poses each Photon shield at the center used by the server's interception rules. */
public final class ShenronOrbitalShieldRenderer {
    private ShenronOrbitalShieldRenderer() { }

    public static void render(ShenronBossEntity boss, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (!boss.hasOrbitalShields() || !ShenronOrbitalShields.valid(boss)) return;
        double time = boss.level().getGameTime() + partial;
        double work = com.bich.shenron.temporal.TemporalEntityTime.time(boss)
                + com.bich.shenron.temporal.TemporalDominion.partial(boss, partial);
        double entry = Math.clamp((time - boss.getOrbitalShieldBorn()) / 12, 0, 1);
        for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++) {
            double angle = ShenronOrbitalShieldRules.angle(work, i);
            double r = ShenronOrbitalShields.radius(boss);
            Vec3 axis = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 at = boss.getPosition(partial).add(axis.scale(r)).add(0,
                    boss.getBbHeight() * .55 + Math.sin(angle * 2) * .12, 0);
            var key = new PhotonSkillVfx.Key(boss.getUUID(), boss.getOrbitalShieldBorn(), i);
            long hit = boss.getOrbitalShieldHit();
            double flash = hit >= 0 && hit % 8 == i ? Math.clamp(1 - (time - hit / 8L) / 7, 0, 1) : 0;
            float health = boss.getOrbitalShieldDurability(i);
            if (health <= 0) continue;
            double size = .65 + .35 * entry;
            model(ORBITAL_PANEL, key, at, axis, size, size, .42, entry, work, BODY);
            if (health / ShenronOrbitalShieldRules.MAX_DURABILITY < .5 || flash > 0)
                model(ORBITAL_CRACK, key, at.add(axis.scale(.034)), axis, size, size, .42,
                        Math.max(.32, flash), work, CUE);
        }
    }

}
