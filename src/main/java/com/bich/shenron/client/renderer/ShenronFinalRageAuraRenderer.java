package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

/** Deterministic, bounded client-only energy: no server particles or repeated sounds. */
public final class ShenronFinalRageAuraRenderer {
    private ShenronFinalRageAuraRenderer() { }

    static boolean active(ShenronBossEntity boss) {
        return boss.isFinalRage() && boss.isPhase5() && boss.isAlive() && !boss.isRemoved()
                && !boss.isDeathCinematic() && !boss.isDeathCharging();
    }

    public static void render(ShenronBossEntity boss, float partial,
                              PoseStack stack, MultiBufferSource buffers) {
        if (!active(boss)) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (ShenronVisualBudget.segments(boss.distanceToSqr(player)) == 0) return;
        float progress = Math.max(0.0F, Math.min(1.0F, boss.getFinalRageProgress(partial)));
        double time = boss.tickCount + partial;
        double scale = Math.max(.5D, Math.min(2.0D, boss.getScale()));
        double intensity = .38D + .62D * progress;
        double speed = time * (.90 + .58 * progress);
        BossCombatVfx.aura(stack, buffers, BossCombatVfx.eye(boss, partial), new Vec3(0, .18 * scale, 0),
                SharedVfx.Profile.SILVER, speed, 1.35 * scale, intensity * .82, boss.getUUID().getLeastSignificantBits());
        BossCombatVfx.aura(stack, buffers, BossCombatVfx.eye(boss, partial), new Vec3(0, .44 * scale, 0),
                SharedVfx.Profile.ETERNITY, speed * 1.12, 1.53 * scale, intensity * .43,
                boss.getUUID().getMostSignificantBits());
    }
}
