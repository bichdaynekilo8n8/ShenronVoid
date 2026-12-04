package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/** Deterministic, bounded client-only energy: no server particles or repeated sounds. */
public final class ShenronFinalRageAuraRenderer {
    private ShenronFinalRageAuraRenderer() { }

    public static void render(ShenronBossEntity boss, float partial,
                              PoseStack stack, MultiBufferSource buffers) {
        if (!boss.isFinalRage() || !boss.isPhase5() || !boss.isAlive() || boss.isRemoved()
                || boss.isDeathCinematic() || boss.isDeathCharging()) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        int segments = ShenronVisualBudget.segments(boss.distanceToSqr(player));
        if (segments == 0) return;
        long visualTick = com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        if (visualTick % 14 == 0) PhotonCombatVfx.play(PhotonCombatVfx.Cue.AURA, boss.getUUID(), visualTick,
                boss.getPosition(partial).add(0, 0.3, 0), null);

        float progress = Math.max(0.0F, Math.min(1.0F, boss.getFinalRageProgress(partial)));
        double time = boss.tickCount + partial;
        double scale = Math.max(.5D, Math.min(2.0D, boss.getScale()));
        double intensity = .38D + .62D * progress;
        VertexConsumer out = buffers.getBuffer(RenderType.dragonRays());
        for (int layer = 0; layer < 3; layer++) {
            double radius = scale * (1.38D + layer * .34D + .10D * Math.sin(time * .09D + layer));
            double y = scale * (.40D + layer * 1.12D);
            double rotation = time * (layer % 2 == 0 ? .035D : -.044D) + layer * 1.7D;
            double pulse = Math.sin(time * .085D + layer);
            int opacity = ShenronVisualBudget.alpha(115 + 25 * layer,
                    (float) (intensity * (.72D + .28D * pulse * pulse)));
            int color = (opacity << 24) | (layer == 1 ? 0xFFF0FF : 0xE8B5FF);
            for (int i = 0; i < segments; i++) {
                double a = rotation + i * Math.PI * 2.0D / segments;
                double b = rotation + (i + 1) * Math.PI * 2.0D / segments;
                double waveA = .19D * Math.sin(a * 4.0D + time * .13D);
                double waveB = .19D * Math.sin(b * 4.0D + time * .13D);
                Vec3 p = new Vec3(Math.cos(a) * radius, y + waveA, Math.sin(a) * radius);
                Vec3 q = new Vec3(Math.cos(b) * radius, y + waveB, Math.sin(b) * radius);
                Vec3 up = new Vec3(0, .032D * scale, 0);
                triangle(out, stack, p.subtract(up), p.add(up), q.add(up), color);
                triangle(out, stack, p.subtract(up), q.add(up), q.subtract(up), color);
            }
        }
        // Eight rising sparks, not eight server-spawned particle entities per tick.
        int motes = segments >= 32 ? 8 : 4;
        for (int i = 0; i < motes; i++) {
            double a = i * Math.PI * 2.0D / motes + time * .028D;
            double lift = (time * .027D + i / (double) motes) % 1.0D;
            double radius = (1.0D + .30D * Math.sin(time * .065D + i)) * scale;
            Vec3 p = new Vec3(Math.cos(a) * radius, (.3D + lift * 3.2D) * scale,
                    Math.sin(a) * radius);
            double size = .09D * scale;
            int color = (ShenronVisualBudget.alpha(190, (float) (intensity * (1 - lift))) << 24) | 0xF4ECFF;
            // Crossed planes keep sparks visible from side-on camera angles.
            triangle(out, stack, p.add(0, size, 0), p.add(-size, 0, 0),
                    p.add(size, 0, 0), color);
            triangle(out, stack, p.add(0, size, 0), p.add(0, 0, -size),
                    p.add(0, 0, size), color);
        }
    }

    private static void triangle(VertexConsumer out, PoseStack stack,
                                 Vec3 a, Vec3 b, Vec3 c, int color) {
        out.addVertex(stack.last(), (float) a.x, (float) a.y, (float) a.z).setColor(color);
        out.addVertex(stack.last(), (float) b.x, (float) b.y, (float) b.z).setColor(color);
        out.addVertex(stack.last(), (float) c.x, (float) c.y, (float) c.z).setColor(color);
    }
}
