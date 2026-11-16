package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/** Shared existing ring/line/bolt geometry. Silver uses an explicit depth-tested material. */
public final class ShenronVfxGeometry extends RenderType {
    private ShenronVfxGeometry(){super("shenron_vfx",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,
            1536,false,true,()->{},()->{});}
    public static final RenderType SILVER = create("shenron_silver",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,1536,false,true,CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
    public static void ring(VertexConsumer out,PoseStack stack,double radius,double width,
                              int segments,double rotation,int color) {
        if(radius<=.001 || (color>>>24)==0)return;
        for(int i=0;i<segments;i++) {
            double a=rotation+i*Math.PI*2/segments,b=rotation+(i+1)*Math.PI*2/segments;
            Vec3 p=new Vec3(Math.cos(a)*(radius-width),0,Math.sin(a)*(radius-width));
            Vec3 q=new Vec3(Math.cos(a)*(radius+width),0,Math.sin(a)*(radius+width));
            Vec3 r=new Vec3(Math.cos(b)*(radius-width),0,Math.sin(b)*(radius-width));
            Vec3 s=new Vec3(Math.cos(b)*(radius+width),0,Math.sin(b)*(radius+width));
            tri(out,stack,p,q,r,color);tri(out,stack,q,s,r,color);
            tri(out,stack,r,q,p,color);tri(out,stack,r,s,q,color);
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
        tri(out,stack,b.add(side),a.subtract(side),a.add(side),color);
        tri(out,stack,b.add(side),b.subtract(side),a.subtract(side),color);
    }
    public static void tri(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,Vec3 c,int color) {
        out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
        out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);
        out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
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
