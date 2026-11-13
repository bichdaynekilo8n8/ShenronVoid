package com.bich.shenron.client.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Shader-independent time lens, exact 36-block spherical boundary and bounded luminous motes. */
public final class TemporalFieldRenderer {
    private TemporalFieldRenderer() { }
    public static void render(ShenronBossEntity boss, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (!TemporalDominion.active(boss)) return;
        var viewer = Minecraft.getInstance().player;
        if (viewer == null) return;
        int detail = ShenronVisualBudget.segments(boss.distanceToSqr(viewer));
        if (detail == 0) return;
        double now = boss.level().getGameTime() + partial;
        double remaining = boss.getTemporalEndTick() - now;
        double age = TemporalClock.DURATION - remaining;
        double envelope = ShenronVisualBudget.envelope(age, TemporalClock.DURATION, 8, 10);
        if (envelope <= 0) return;
        VertexConsumer out = buffers.getBuffer(RenderType.dragonRays());
        int alpha = (int) (74 * envelope);
        // Longitude/latitude arcs mark the actual field without drawing an opaque dome.
        for (int i = 0; i < 3; i++) {
            stack.pushPose();
            if (i == 1) stack.mulPose(Axis.XP.rotationDegrees(90));
            if (i == 2) stack.mulPose(Axis.ZP.rotationDegrees(90));
            ring(out, stack, 36, .025, now * .004, (alpha << 24) | 0x98D9FF, detail);
            stack.popPose();
        }
        // Precessing rings and displaced slivers make the interior appear to fold in space.
        for (int i = 0; i < 3; i++) {
            stack.pushPose();stack.translate(0, 1.3, 0);
            stack.mulPose(Axis.YP.rotationDegrees((float) (now * (i == 1 ? -2 : 1.3) + i * 60)));
            stack.mulPose(Axis.ZP.rotationDegrees(55 + i * 21));
            stack.scale(1, .64F, 1);
            ring(out, stack, 2.2 + i * .65 + Math.sin(now * .07 + i) * .12, .035,
                    now * .025, ((int) (150 * envelope) << 24) | (i == 1 ? 0xBD8EFF : 0xC2F4FF), detail);
            stack.popPose();
        }
        int moteCount = detail >= 64 ? 48 : detail >= 32 ? 24 : 8;
        for (int i = 0; i < moteCount; i++) {
            double y = 1 - 2 * (i + .5) / moteCount;
            double a = i * 2.399963 + now * .004;
            double r = Math.sqrt(1 - y * y) * 35.8;
            Vec3 p = new Vec3(Math.cos(a) * r, y * 35.8, Math.sin(a) * r);
            double blink = .4 + .6 * Math.pow(Math.sin(now * .06 + i), 2);
            int color = ((int) (170 * envelope * blink) << 24) | 0xB2DFFF;
            tri(out, stack, p.add(0,.12,0),p.add(-.055,0,0),p.add(.055,0,0),color);
            tri(out, stack, p.add(0,-.12,0),p.add(.055,0,0),p.add(-.055,0,0),color);
        }
    }
    private static void ring(VertexConsumer out, PoseStack stack, double radius, double width,
                             double rotation, int color, int segments) {
        for (int i=0; i<segments; i++) {
            double a=rotation+i*Math.PI*2/segments,b=rotation+(i+1)*Math.PI*2/segments;
            Vec3 p=new Vec3(Math.cos(a)*(radius-width),0,Math.sin(a)*(radius-width));
            Vec3 q=new Vec3(Math.cos(a)*(radius+width),0,Math.sin(a)*(radius+width));
            Vec3 r=new Vec3(Math.cos(b)*(radius-width),0,Math.sin(b)*(radius-width));
            Vec3 s=new Vec3(Math.cos(b)*(radius+width),0,Math.sin(b)*(radius+width));
            tri(out,stack,p,q,r,color);tri(out,stack,q,s,r,color);
            tri(out,stack,r,q,p,color);tri(out,stack,r,s,q,color);
        }
    }
    private static void tri(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,Vec3 c,int color) {
        out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
        out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);
        out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
    }
}
