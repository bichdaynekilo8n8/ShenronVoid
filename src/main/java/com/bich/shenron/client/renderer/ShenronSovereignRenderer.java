package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/** Bounded, deterministic 3D FX. No effect entities, block writes, server particles or global GL state. */
public final class ShenronSovereignRenderer {
    private ShenronSovereignRenderer() { }
    private static final int VIOLET = 0xAC72FF, SILVER = 0xE8E9FF;

    public static void render(ShenronBossEntity boss, float partial, PoseStack stack,
                              MultiBufferSource buffers) {
        if (!boss.isPhase5() || boss.isShadowClone() || boss.isDeathCinematic()
                || boss.isDeathLanding() || boss.isDeathCharging()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || boss.distanceToSqr(mc.player) > 96*96) return;
        boolean ritual = boss.isPhaseFiveAwakening();
        if (!ritual && !boss.hasShield()) return;
        double time = ritual ? Math.min(400, boss.getPhaseFiveAwakeningTicks() + partial)
                : boss.tickCount + partial;
        int segments = boss.distanceToSqr(mc.player) < 32*32 ? 64 : 32;
        VertexConsumer out = buffers.getBuffer(RenderType.dragonRays());
        if (!ritual) {
            // A restrained sovereign halo during combat, rather than retaining the full ritual.
            stack.pushPose();
            stack.translate(0, 1.4, 0);
            stack.mulPose(Axis.YP.rotationDegrees(-boss.yBodyRot));
            stack.mulPose(Axis.XP.rotationDegrees(90));
            ring(out, stack, 1.12, .022, segments, time*.008, argb(65,VIOLET));
            sigils(out, stack, 1.12, 10, time*.008, argb(130,SILVER));
            stack.popPose();
            return;
        }
        float t = (float)time;
        Vec3 corePosition=coreOffset(boss,partial);
        if (t < 102) souls(out, stack, t, segments == 64 ? 32 : 16,corePosition);
        if (t >= 100 && t < 220) {
            // Heartbeat propagates once per beat as a thin ground wave.
            double beat = ((t - 100) % 26) / 26.0;
            stack.pushPose(); stack.translate(0, .07, 0);
            ring(out, stack, .5 + 3*beat, .018, segments, 0,
                    argb((int)(95*(1-beat)),VIOLET)); stack.popPose();
        }
        if (t >= 214 && t < 400) {
            float appear = ShenronPhase5Rules.between(t,214,240);
            float compress = ShenronPhase5Rules.compression(t);
            float release = ShenronPhase5Rules.between(t,380,395);
            double radius = (2.25 + .25*Math.sin(time*.025)) * (1-.90*compress);
            double opacity = appear * (1-release);
            for (int i=0;i<3;i++) {
                stack.pushPose(); stack.translate(0, 1.3+(i-1)*.65*(1-compress), 0);
                stack.mulPose(Axis.ZP.rotationDegrees((i-1)*36F));
                stack.mulPose(Axis.XP.rotationDegrees(i==1?25F:12F));
                double rotation = time * (i==1 ? -.016 : .012) * (1+i*.15);
                double r = radius*(1+i*.13);
                ring(out,stack,r,.026,segments,rotation,argb((int)(150*opacity),VIOLET));
                ring(out,stack,r*.91,.012,segments,rotation,argb((int)(115*opacity),SILVER));
                sigils(out,stack,r*.95,12,rotation,argb((int)(200*opacity),SILVER));
                // Hexagram chords expose each circle as a real 3D magic seal.
                for(int j=0;j<6;j++) {
                    double a=rotation+j*Math.PI/3,b=a+Math.PI*2/3;
                    line(out,stack,new Vec3(Math.cos(a)*r*.84,0,Math.sin(a)*r*.84),
                            new Vec3(Math.cos(b)*r*.84,0,Math.sin(b)*r*.84),.009,
                            argb((int)(95*opacity),VIOLET));
                }
                stack.popPose();
            }
        }
        if (t >= 220 && t < 386) {
            int branches = segments==64 ? 5 : 3;
            float envelope=ShenronPhase5Rules.between(t,220,248)
                    *(1-ShenronPhase5Rules.between(t,380,386));
            double pull=ShenronPhase5Rules.compression(t);
            // Only a short arc cluster is visible at a time; phase is deterministic per boss/tick.
            int frame=(int)(time/3);
            for(int i=0;i<branches;i++) {
                double angle=i*Math.PI*2/branches+frame*.43+boss.getId()*.1;
                double radius=(6+i*.7)*(1-.78*pull);
                Vec3 start=new Vec3(Math.cos(angle)*radius, 5+(i%3), Math.sin(angle)*radius);
                Vec3 end=corePosition;
                bolt(out,stack,start,end,frame*17L+i*173L,.022,argb((int)(185*envelope),SILVER));
                Vec3 branch=start.lerp(end,.45);
                bolt(out,stack,branch.add(.8,1.2,-.7),branch,frame*11L+i,.012,
                        argb((int)(120*envelope),VIOLET));
            }
        }
        if(t>=300 && t<386) {
            // Optical space-fold: nested, precessing dark/violet ellipses. Does not touch framebuffers.
            // No shader dependency: compatible with the existing Geo renderer and resource packs.
            float c=ShenronPhase5Rules.compression(t);
            float vanish=1-ShenronPhase5Rules.between(t,380,386);
            for(int i=0;i<4;i++) {
                stack.pushPose(); stack.translate(0,1.5,0);
                stack.mulPose(Axis.YP.rotationDegrees((float)(time*1.3+i*45)));
                stack.mulPose(Axis.ZP.rotationDegrees(65+i*11));
                stack.scale(1,.72F,1);
                double r=(1.4+i*.34)*(1-.88*c);
                ring(out,stack,r,.045,segments,time*.03,argb((int)(100*vanish),0x190B30));
                ring(out,stack,r+.035,.009,segments,-time*.03,argb((int)(135*vanish),VIOLET));
                stack.popPose();
            }
        }
        if(t>=380) {
            double p=ShenronPhase5Rules.between(t,380,400);
            // Outer diameter is exactly 64; secondary ripples remain inside it.
            double radius=ShenronPhase5Rules.WAVE_RADIUS*p;
            int alpha=(int)(215*(1-ShenronPhase5Rules.between(t,390,400)));
            stack.pushPose(); stack.translate(0,.10,0);
            ring(out,stack,radius,.09,segments,0,argb(alpha,SILVER));
            ring(out,stack,radius*.91,.035,segments,0,argb(alpha/2,VIOLET));
            if(t<394) {
                // Subtle rainbow fringe only at the release, never across the whole body.
                for(int i=0;i<7;i++) {
                    double a=i*Math.PI*2/7;
                    line(out,stack,new Vec3(Math.cos(a)*radius*.96,0,Math.sin(a)*radius*.96),
                            new Vec3(Math.cos(a)*radius,0,Math.sin(a)*radius),.025,
                            argb(alpha/3,rainbow(i)));
                }
            }
            stack.popPose();
        }
    }

    public static Vec3 coreOffset(ShenronBossEntity boss,float partial) {
        float t=boss.isPhaseFiveAwakening()?Math.min(400,boss.getPhaseFiveAwakeningTicks()+partial):400;
        var m=new org.joml.Matrix4f();
        // The first four exported joints are root -> pelvis -> waist -> body.
        for(int index=0;index<4;index++) {
            float pivot=index==0?0:.75F;
            m.translate(com.bich.shenron.client.animation.ShenronPhase5Pose.position(index,0,t)/16,
                    com.bich.shenron.client.animation.ShenronPhase5Pose.position(index,1,t)/16,
                    com.bich.shenron.client.animation.ShenronPhase5Pose.position(index,2,t)/16);
            m.translate(0,pivot,0);
            m.rotateZ(com.bich.shenron.client.animation.ShenronPhase5Pose.rotation(index,2,t));
            m.rotateY(com.bich.shenron.client.animation.ShenronPhase5Pose.rotation(index,1,t));
            m.rotateX(com.bich.shenron.client.animation.ShenronPhase5Pose.rotation(index,0,t));
            m.translate(0,-pivot,0);
        }
        var v=m.transformPosition(new org.joml.Vector3f(0,1.25F,-4.95F/16));
        v.mul(1.2F*boss.getScale());
        v.rotateY((float)Math.toRadians(180-boss.yBodyRot));
        return new Vec3(v.x,v.y,v.z);
    }

    private static void souls(VertexConsumer out,PoseStack stack,float t,int count,Vec3 core) {
        float convergence=ShenronPhase5Rules.between(t,54,100);
        float alpha=ShenronPhase5Rules.between(t,28,42)
                *(1-ShenronPhase5Rules.between(t,94,102));
        for(int i=0;i<count;i++) {
            double phase=i*2.39996323;
            double r=(.55+(i%7)*.16)*(1-convergence)+.05;
            double a=phase+t*(.028+convergence*.04);
            double y=.35+(i%9)*.17;
            y=y*(1-convergence)+core.y*convergence;
            Vec3 p=new Vec3(Math.cos(a)*r+core.x*convergence,y,Math.sin(a)*r+core.z*convergence);
            Vec3 q=new Vec3(Math.cos(a-.22)*r+core.x*convergence,y-.12*(1-convergence),
                    Math.sin(a-.22)*r+core.z*convergence);
            line(out,stack,q,p,.018,argb((int)(200*alpha),i%3==0?SILVER:VIOLET));
            shard(out,stack,p,.035+(i%4)*.008,t*.03+i,argb((int)(220*alpha),SILVER));
        }
    }

    public static void renderFarewell(LindverEntity body,float partial,PoseStack stack,
                                       MultiBufferSource buffers) {
        float t=Math.min(60,body.getFarewellTicks()+partial);
        float crack=ShenronPhase5Rules.between(t,12,32);
        float dissolve=ShenronPhase5Rules.between(t,30,60);
        if(crack<=0)return;
        VertexConsumer out=buffers.getBuffer(RenderType.dragonRays());
        stack.pushPose(); stack.mulPose(Axis.YP.rotationDegrees(180-body.yBodyRot));
        // Fissures lie outside the torso and split into physical soul slivers.
        for(int i=0;i<14;i++) {
            double a=i*2.39996323;
            Vec3 p=new Vec3(Math.cos(a)*(.27+dissolve*.75),.6+(i%7)*.16,
                    Math.sin(a)*(.25+dissolve*.75));
            float opacity=crack*(1-dissolve);
            line(out,stack,p,p.add(.025,.13,.02),.012,argb((int)(230*opacity),SILVER));
            shard(out,stack,p,.025+.04*dissolve,t*.05+i,argb((int)(180*opacity),VIOLET));
        }
        stack.popPose();
    }

    /** Called on the actual chest bone, so the heartbeat cannot slide off the kneeling body. */
    public static void core(PoseStack stack,MultiBufferSource buffers,float t,boolean ritual) {
        VertexConsumer out=buffers.getBuffer(RenderType.dragonRays());
        float pulse=ritual?ShenronPhase5Rules.corePulse(t):.45F;
        stack.pushPose(); stack.mulPose(Axis.XP.rotationDegrees(90));
        ring(out,stack,.14+.06*pulse,.012,32,t*.03,argb(205,SILVER));
        ring(out,stack,.25+.10*pulse,.008,32,-t*.02,argb(145,VIOLET));
        stack.popPose();
    }

    private static void ring(VertexConsumer out,PoseStack stack,double radius,double width,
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
    private static void sigils(VertexConsumer out,PoseStack stack,double radius,int count,
                                double angle,int color) {
        for(int i=0;i<count;i++) {
            double a=angle+i*Math.PI*2/count;
            Vec3 p=new Vec3(Math.cos(a)*radius,0,Math.sin(a)*radius);
            Vec3 n=new Vec3(Math.cos(a),0,Math.sin(a));
            Vec3 side=new Vec3(-n.z,0,n.x);
            line(out,stack,p.add(n.scale(-.09)),p.add(n.scale(.09)),.013,color);
            line(out,stack,p.add(side.scale(-.05)),p.add(side.scale(.05)),.010,color);
        }
    }
    private static void bolt(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,long seed,
                              double width,int color) {
        Vec3 last=a;
        for(int i=1;i<=12;i++) {
            double f=i/12.0;
            double jitter=Math.sin(i*29.7+seed)*.24*Math.sin(f*Math.PI);
            Vec3 p=a.lerp(b,f).add(jitter,Math.cos(seed+i*9.3)*.14*Math.sin(f*Math.PI),-jitter*.7);
            line(out,stack,last,p,width,color);last=p;
        }
    }
    private static void shard(VertexConsumer out,PoseStack stack,Vec3 p,double size,double angle,int color) {
        Vec3 a=p.add(0,size*2,0),b=p.add(0,-size*2,0);
        Vec3 c=p.add(Math.cos(angle)*size,0,Math.sin(angle)*size);
        Vec3 d=p.add(-Math.cos(angle)*size,0,-Math.sin(angle)*size);
        tri(out,stack,a,c,b,color);tri(out,stack,a,b,d,color);
        tri(out,stack,b,c,a,color);tri(out,stack,d,b,a,color);
    }
    private static void line(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,double width,int color) {
        Vec3 delta=b.subtract(a);
        if(delta.lengthSqr()<1.0E-10)return;
        Vec3 side=delta.cross(Math.abs(delta.y)>delta.length()*.95?new Vec3(1,0,0):new Vec3(0,1,0))
                .normalize().scale(width);
        tri(out,stack,a.add(side),a.subtract(side),b.add(side),color);
        tri(out,stack,a.subtract(side),b.subtract(side),b.add(side),color);
        tri(out,stack,b.add(side),a.subtract(side),a.add(side),color);
        tri(out,stack,b.add(side),b.subtract(side),a.subtract(side),color);
    }
    private static void tri(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,Vec3 c,int color) {
        out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
        out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);
        out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
    }
    private static int argb(int a,int rgb) { return (Math.max(0,Math.min(255,a))<<24)|rgb; }
    private static int rainbow(int i) {
        return switch(i) {case 0->0xFF85AD;case 1->0xFFCC99;case 2->0xFFF2B0;case 3->0xB4F4D0;
            case 4->0xA4E4FF;case 5->0xADA7FF;default->0xE2A8FF;};
    }
}
