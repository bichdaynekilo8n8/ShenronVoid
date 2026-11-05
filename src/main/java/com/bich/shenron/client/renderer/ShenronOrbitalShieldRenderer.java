package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ShenronOrbitalShieldRules;
import com.bich.shenron.combat.ShenronOrbitalShields;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;

import java.util.Map;
import java.util.WeakHashMap;

/** Client-only, texture-free energy geometry. No entity ticks, collision boxes or per-frame packets. */
public final class ShenronOrbitalShieldRenderer {
    private static final double[][] OUTLINE = {{0,1.1},{-.67,.65},{-.58,-.6},{0,-1.05},{.58,-.6},{.67,.65}};
    private static final Map<ShenronBossEntity, Long> MOTES = new WeakHashMap<>();
    private ShenronOrbitalShieldRenderer() { }

    public static void render(ShenronBossEntity boss, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (!boss.hasOrbitalShields() || !ShenronOrbitalShields.valid(boss)) return;
        long tick = boss.level().getGameTime();
        double time = tick + partial;
        double orbitTime = com.bich.shenron.temporal.TemporalEntityTime.time(boss)
                + com.bich.shenron.temporal.TemporalDominion.partial(boss, partial);
        float entry = (float) Math.max(0.0D, Math.min(1.0D, (time - boss.getOrbitalShieldBorn()) / 12.0D));
        boolean motes = tick % 8 == 0 && !Long.valueOf(tick).equals(MOTES.get(boss));
        if (motes) MOTES.put(boss, tick);
        VertexConsumer out = buffers.getBuffer(RenderType.dragonRays());
        for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++) {
            float health = boss.getOrbitalShieldDurability(i);
            if (health <= 0) continue;
            double angle = ShenronOrbitalShieldRules.angle(orbitTime, i);
            double r = ShenronOrbitalShields.radius(boss);
            double x = Math.cos(angle) * r, z = Math.sin(angle) * r;
            double y = boss.getBbHeight() * .55D + Math.sin(angle * 2) * .12D;
            long hit = boss.getOrbitalShieldHit();
            float flash = hit >= 0 && hit % 8 == i
                    ? (float) Math.max(0, Math.min(1, 1 - (time - hit / 8L) / 7.0D)) : 0;
            float ratio = health / ShenronOrbitalShieldRules.MAX_DURABILITY;
            int rgb = ratio > .4F ? 0x8AE8FF : 0xB78FFF;
            int edge = ((int)((150 + flash * 100) * entry) << 24) | rgb;
            int fill = ((int)((25 + flash * 85) * entry) << 24) | rgb;
            stack.pushPose();
            stack.translate(x, y, z);
            stack.mulPose(Axis.YP.rotation((float)(Math.PI / 2 - angle)));
            float scale = .65F + .35F * entry;
            stack.scale(scale, scale, scale);
            for (int k = 0; k < OUTLINE.length; k++) {
                double[] a = OUTLINE[k], b = OUTLINE[(k+1)%OUTLINE.length];
                tri(out, stack, 0, 0, a[0]*.9, a[1]*.9, b[0]*.9, b[1]*.9, fill);
                tri(out, stack, a[0],a[1], b[0],b[1], a[0]*.9,a[1]*.9, edge);
                tri(out, stack, b[0],b[1], b[0]*.9,b[1]*.9, a[0]*.9,a[1]*.9, edge);
            }
            // Rotating diamond seal, plus a jagged fracture when the ward is badly damaged.
            stack.pushPose();
            stack.mulPose(Axis.ZP.rotation((float)(orbitTime * .035 + i)));
            for (int k=0;k<4;k++) {
                stack.mulPose(Axis.ZP.rotationDegrees(90));
                tri(out, stack, 0,.43, -.12,0, .12,0, edge);
            }
            stack.popPose();
            if (ratio < .5F) {
                tri(out,stack,-.4,.6, .03,.02, -.03,.01,0xCCFFFFFF);
                tri(out,stack,-.03,.01, .26,-.7, .02,-.05,0xAAFFFFFF);
            }
            stack.popPose();
            if (motes) {
                var p = boss.getPosition(partial);
                boss.level().addParticle(ParticleTypes.END_ROD, p.x+x, p.y+y+.8, p.z+z,
                        -Math.sin(angle)*.012, .012, Math.cos(angle)*.012);
            }
        }
    }

    private static void tri(VertexConsumer out, PoseStack stack,
                            double ax,double ay,double bx,double by,double cx,double cy,int color) {
        out.addVertex(stack.last(),(float)ax,(float)ay,0).setColor(color);
        out.addVertex(stack.last(),(float)bx,(float)by,0).setColor(color);
        out.addVertex(stack.last(),(float)cx,(float)cy,0).setColor(color);
        out.addVertex(stack.last(),(float)cx,(float)cy,0).setColor(color);
        out.addVertex(stack.last(),(float)bx,(float)by,0).setColor(color);
        out.addVertex(stack.last(),(float)ax,(float)ay,0).setColor(color);
    }
}
