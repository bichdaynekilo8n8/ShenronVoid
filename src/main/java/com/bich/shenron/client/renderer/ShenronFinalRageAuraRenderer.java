package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import static com.bich.shenron.client.renderer.PhotonSkillVfx.*;

/** Three persistent asset layers driven by synchronized, world-clock rage progress. */
public final class ShenronFinalRageAuraRenderer {
    private ShenronFinalRageAuraRenderer() {}

    private static boolean active(ShenronBossEntity boss) {
        return boss.isFinalRage() && boss.isPhase5() && boss.isAlive() && !boss.isRemoved()
                && !boss.isInvisible() && !boss.isDeathCinematic() && !boss.isDeathCharging();
    }

    public static void render(ShenronBossEntity boss, float partial, PoseStack pose, MultiBufferSource buffers) {
        if (!active(boss)) return;
        double time = boss.level().getGameTime() + partial;
        double progress = boss.getFinalRageProgress(partial);
        double anticipation = Math.clamp(progress * 18, 0, 1);
        double intensity = .37 + .56 * anticipation;
        double height = boss.getBbHeight();
        double radius = boss.getBbWidth() * (1.25 + anticipation * .55);
        Vec3 origin = boss.getPosition(partial);
        model(Asset.RAGE_MANTLE, boss.getUUID(), origin, axis(time * .075), radius, height * 1.18,
                radius, intensity, time, Priority.BODY);
        model(Asset.RAGE_EMBERS, boss.getUUID(), origin.add(0, height * .54, 0), axis(-time * .1),
                radius * 1.54, height * .72, radius * 1.54, intensity * .8, time, Priority.DECORATION);
        FractureLens.skill(origin.add(0, height * .51, 0), height * 1.2, .19 * intensity, time, false);
    }

    /** Called in the transformed sovereign_core bone frame. */
    public static boolean core(PoseStack pose, ShenronBossEntity boss, float partial) {
        if (!active(boss)) return false;
        var relative = pose.last().pose().getTranslation(new Vector3f());
        var world = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                .add(relative.x, relative.y, relative.z);
        double time = boss.level().getGameTime() + partial;
        double pulse = .5 + .5 * Math.sin(time * .41);
        double size = boss.getScale() * (.115 + pulse * .038);
        model(Asset.RAGE_CORE, boss.getUUID(), world, axis(time * .12), size, size, size,
                .85 + pulse * .15, time, Priority.BODY);
        return true;
    }

    private static Vec3 axis(double angle) { return new Vec3(Math.sin(angle), 0, Math.cos(angle)); }
}
