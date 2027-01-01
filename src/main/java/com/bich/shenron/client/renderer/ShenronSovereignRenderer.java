package com.bich.shenron.client.renderer;

import com.bich.shenron.client.renderer.SkillMeshes.*;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Bounded, deterministic 3D FX. No effect entities, block writes, server particles or global GL state. */
public final class ShenronSovereignRenderer {
    private ShenronSovereignRenderer() { }

    public static void render(ShenronBossEntity boss, float partial) {
        ShenronPhaseArt.settledCrown(boss, partial);
        if (!boss.shouldRenderSovereign() || !boss.hasShield() || boss.isPhaseFiveAwakening()
                || boss.isFinalRage() || boss.isDeathLanding() || boss.isDeathCinematic() || boss.isDeathCharging()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || boss.level() != mc.level || boss.isRemoved() || boss.isInvisible()
                || boss.distanceToSqr(mc.player) > 96 * 96) return;
        SkillMeshes.model(Asset.SILVER_WARD, new Key(boss.getUUID(), 3, 0),
                boss.getPosition(partial).add(0, 1.4, 0), SkillMeshes.FORWARD,
                1.12, 1.4, 1.12, .27, boss.tickCount + partial, Priority.BODY);
    }

    public static void core(PoseStack stack, float tick) {
        var point = SkillMeshes.socket(stack, 0, 0, 0);
        SkillMeshes.model(Asset.RAGE_CORE, new Key(point, 3, 8), point, SkillMeshes.FORWARD,
                .167, .167, .167, .82, tick, Priority.BODY);
    }
}
