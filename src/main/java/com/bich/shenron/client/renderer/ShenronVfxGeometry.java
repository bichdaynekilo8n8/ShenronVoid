package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Shared existing ring/line/bolt geometry. Silver uses an explicit depth-tested material. */
public final class ShenronVfxGeometry {
    private ShenronVfxGeometry() { }

    public static final RenderType SILVER = CinematicRenderPipeline.mesh("shenron_silver",
            CinematicRenderPipeline.WHITE, VertexFormat.Mode.TRIANGLES, true, false);

    public static void surface(VertexConsumer vertex) {
        vertex.setUv(.5F, .5F).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    private static void face(VertexConsumer out, PoseStack.Pose pose, Vec3 point, Vec3 normal, int color) {
        out.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(color)
                .setUv(.5F, .5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }
    public static void ring(VertexConsumer out,PoseStack stack,double radius,double width,
                              int segments,double rotation,int color) {
        if (radius <= .001 || segments < 3 || (color >>> 24) == 0) return;
        double inner = radius - width, outer = radius + width;
        Vec3 previousInner = new Vec3(Math.cos(rotation) * inner, 0, Math.sin(rotation) * inner);
        Vec3 previousOuter = new Vec3(Math.cos(rotation) * outer, 0, Math.sin(rotation) * outer);
        for (int i = 1; i <= segments; i++) {
            double angle = rotation + i * Math.TAU / segments;
            double x = Math.cos(angle), z = Math.sin(angle);
            Vec3 nextInner = new Vec3(x * inner, 0, z * inner);
            Vec3 nextOuter = new Vec3(x * outer, 0, z * outer);
            tri(out, stack, previousInner, previousOuter, nextInner, color);
            tri(out, stack, previousOuter, nextOuter, nextInner, color);
            previousInner = nextInner;
            previousOuter = nextOuter;
        }
    }
    public static void bolt(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,long seed,
                              double width,int color) {
        Vec3 last=a;
        for(int i=1;i<=12;i++) {
            double f=i/12.0;
            double jitter=Math.sin(i*29.7+seed)*.24*Math.sin(f*Math.PI);
            Vec3 p=a.lerp(b,f).add(jitter,Math.cos(seed+i*9.3)*.14*Math.sin(f*Math.PI),-jitter*.7);
            line(out,stack,last,p,width,color);last=p;
        }
    }
    public static void line(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,double width,int color) {
        Vec3 delta=b.subtract(a);
        if(delta.lengthSqr()<1.0E-10)return;
        Vec3 side=delta.cross(Math.abs(delta.y)>delta.length()*.95?new Vec3(1,0,0):new Vec3(0,1,0))
                .normalize().scale(width);
        tri(out,stack,a.add(side),a.subtract(side),b.add(side),color);
        tri(out,stack,a.subtract(side),b.subtract(side),b.add(side),color);
    }
    public static void tri(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,Vec3 c,int color) {
        var pose = stack.last();
        var normal = b.subtract(a).cross(c.subtract(a)).normalize();
        face(out, pose, a, normal, color);
        face(out, pose, b, normal, color);
        face(out, pose, c, normal, color);
    }
    public static void shortBolt(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,long seed,double width,double jitter,int color){
        // Keep onset/segment differences after conversion to double (UUID longs exceed 2^53).
        double phase=(seed^(seed>>>32))&0xffffL;
        Vec3 last=a;
        for(int i=1;i<=6;i++){
            double f=i/6D,w=Math.sin(f*Math.PI);
            Vec3 p=a.lerp(b,f).add(Math.sin(i*29.7+phase)*jitter*w,Math.cos(phase+i*9.3)*jitter*w,0);
            line(out,stack,last,p,width,color);last=p;
        }
    }
    public static int color(double alpha,int rgb){return (Math.clamp((int)Math.round(alpha*255),0,255)<<24)|rgb;}
    /** Explicit finite segment count for cinematic branches; existing combat bolt remains unchanged. */
    public static void boundedBolt(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,long seed,
            int segments,double width,double jitter,int color){
        double phase=(seed^(seed>>>32))&0xffffL;Vec3 last=a;
        for(int i=1;i<=segments;i++){
            double u=i/(double)segments,w=Math.sin(Math.PI*u);
            Vec3 next=a.lerp(b,u).add(Math.sin(phase+i*29.7)*jitter*w/Math.sqrt(2),Math.cos(phase+i*9.3)*jitter*w/Math.sqrt(2),0);
            line(out,stack,last,next,width,color);last=next;
        }
    }
}
