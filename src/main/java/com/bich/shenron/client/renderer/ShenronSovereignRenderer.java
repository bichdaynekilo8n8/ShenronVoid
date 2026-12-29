package com.bich.shenron.client.renderer;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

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
        if (!boss.shouldRenderSovereign() || boss.isDeathCinematic()
                || boss.isDeathLanding() || boss.isDeathCharging()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || boss.level() != mc.level || boss.isRemoved() || boss.isInvisible()) return;
        boolean ritual = boss.isPhaseFiveAwakening();
        if(ritual&&!boss.canRenderRebirth())return;
        if (!ritual && !boss.hasShield()) return;
        double time = ritual ? boss.getCinematicTicks(partial)
                : boss.tickCount + partial;
        double distance=boss.distanceToSqr(ritual?mc.gameRenderer.getMainCamera().getPosition():mc.player.position());
        if(distance>96*96)return;
        int segments = distance<32*32?64:32;
        if(ritual){int quality=2-mc.options.particles().get().getId();if(quality==0)segments=16;else if(quality==1)segments=Math.min(32,segments);}
        VertexConsumer out = buffers.getBuffer(ritual?ShenronVfxGeometry.SILVER:RenderType.dragonRays());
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
        float t = (float)time;if(t>=400)return;
        Vec3 ground=boss.getRebirthAnchor().subtract(boss.getPosition(partial));
        Vec3 corePosition=coreOffset(boss,partial);
        if (t < 102) souls(out, stack, t, segments == 64 ? 32 : 16,corePosition,boss.getRebirthSoulOrigin(partial).subtract(boss.getPosition(partial)));
        for(int i=0;i<3;i++){
            float age=t-com.bich.shenron.combat.ShenronPhase5Ritual.heartbeatTick(i);if(age<0||age>=26)continue;
            double beat=age/26D;float prominence=1-.75F*ShenronPhase5Rules.between(t,160,178);
            stack.pushPose();try{stack.translate(ground.x,ground.y+.07,ground.z);
                ring(out,stack,.5+3*beat,.018,segments,0,argb((int)(95*(1-beat)*prominence),VIOLET));
            }finally{stack.popPose();}
        }
        if (t >= 214 && t < 400) {
            float appear = ShenronPhase5Rules.between(t,214,240);
            float compress = ShenronPhase5Rules.compression(t);
            float release = ShenronPhase5Rules.between(t,380,395);
            double radius = (2.25 + .25*Math.sin(time*.025)) * (1-.90*compress);
            double opacity = appear * (1-release)*(1-.65*ShenronPhase5Rules.between(t,352,376));
            for (int i=0;i<3;i++) {
                stack.pushPose(); stack.translate(0, 1.3+(i-1)*.65*(1-compress), 0);
                stack.mulPose(Axis.ZP.rotationDegrees((i-1)*36F));
                stack.mulPose(Axis.XP.rotationDegrees(i==1?25F:12F));
                double rotation = (time-Math.clamp(time-376,0,4)) * (i==1 ? -.016 : .012) * (1+i*.15);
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
                    *(1-ShenronPhase5Rules.between(t,380,386))*(1-.8F*ShenronPhase5Rules.between(t,352,376));
            double pull=ShenronPhase5Rules.compression(t);
            // Only a short arc cluster is visible at a time; phase is deterministic per boss/tick.
            int frame=(int)((time-Math.clamp(time-376,0,4))/3);
            int identity=(int)(boss.getUUID().getLeastSignificantBits()^boss.getUUID().getMostSignificantBits())&0xffff;
            for(int i=0;i<branches;i++) {
                double angle=i*Math.PI*2/branches+frame*.43+identity*.01;
                double radius=(6+i*.7)*(1-.78*pull);
                Vec3 start=new Vec3(Math.cos(angle)*radius, 5+(i%3), Math.sin(angle)*radius);
                Vec3 end=corePosition;
                bolt(out,stack,start,end,frame*17L+i*173L+identity,.022,argb((int)(185*envelope),SILVER));
                Vec3 branch=start.lerp(end,.45);
                bolt(out,stack,branch.add(.8,1.2,-.7),branch,frame*11L+i+identity,.012,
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
            stack.pushPose(); stack.translate(ground.x,ground.y+.10,ground.z);
            waveRim(out,stack,radius,.09,segments,argb(alpha,SILVER));
            waveRim(out,stack,radius*.91,.035,segments,argb(alpha/2,VIOLET));
            if(t<394) {
                // Silver/violet fringe stays inside the visual envelope.
                for(int i=0;i<7;i++) {
                    double a=i*Math.PI*2/7;
                    line(out,stack,new Vec3(Math.cos(a)*radius*.96,0,Math.sin(a)*radius*.96),
                            new Vec3(Math.cos(a)*radius,0,Math.sin(a)*radius),.025,
                            argb(alpha/3,i%3==0?SILVER:i%3==1?VIOLET:0x533073));
                }
            }
            stack.popPose();
        }
    }

    public static Vec3 coreOffset(ShenronBossEntity boss,float partial) {
        float t=boss.isPhaseFiveAwakening()?boss.getCinematicTicks(partial):400;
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

    private static void souls(VertexConsumer out,PoseStack stack,float t,int count,Vec3 core,Vec3 origin) {
        float convergence=ShenronPhase5Rules.between(t,54,100);
        float alpha=ShenronPhase5Rules.between(t,28,42)
                *(1-ShenronPhase5Rules.between(t,94,102));
        for(int i=0;i<count;i++) {
            double phase=i*2.39996323;
            double r=(.55+(i%7)*.16)*(1-convergence)+.05;
            double a=phase+t*(.028+convergence*.04);
            double y=.35+(i%9)*.17;
            y=y*(1-convergence)+core.y*convergence;
            Vec3 p=new Vec3(origin.x*(1-convergence)+Math.cos(a)*r+core.x*convergence,origin.y*(1-convergence)+y,origin.z*(1-convergence)+Math.sin(a)*r+core.z*convergence);
            Vec3 q=p.add(-Math.sin(a)*.08*(1-convergence),-.12*(1-convergence),Math.cos(a)*.08*(1-convergence));
            line(out,stack,q,p,.018,argb((int)(200*alpha),i%3==0?SILVER:VIOLET));
            shard(out,stack,p,.035+(i%4)*.008,t*.03+i,argb((int)(220*alpha),SILVER));
        }
    }

    public static void renderFarewell(LindverEntity body,float partial,PoseStack stack,
                                       MultiBufferSource buffers) {
        float t=Math.min(60,body.getFarewellTicks()+partial);
        if(t>=60)return;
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
        VertexConsumer out=buffers.getBuffer(ritual?ShenronVfxGeometry.SILVER:RenderType.dragonRays());
        float pulse=ritual?com.bich.shenron.combat.ShenronCinematicPresentation.sovereignRingPulse(t):.45F;
        stack.pushPose(); stack.mulPose(Axis.XP.rotationDegrees(90));
        ring(out,stack,.14+.06*pulse,.012,32,t*.03,argb(205,SILVER));
        ring(out,stack,.25+.10*pulse,.008,32,-t*.02,argb(145,VIOLET));
        stack.popPose();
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

    private static void shard(VertexConsumer out,PoseStack stack,Vec3 p,double size,double angle,int color) {
        Vec3 a=p.add(0,size*2,0),b=p.add(0,-size*2,0);
        Vec3 c=p.add(Math.cos(angle)*size,0,Math.sin(angle)*size);
        Vec3 d=p.add(-Math.cos(angle)*size,0,-Math.sin(angle)*size);
        tri(out,stack,a,c,b,color);tri(out,stack,a,b,d,color);
        tri(out,stack,b,c,a,color);tri(out,stack,d,b,a,color);
    }


    private static int argb(int a,int rgb) { return (Math.max(0,Math.min(255,a))<<24)|rgb; }
    /** Radius is the outside edge, including the strip thickness. Never creates a hitbox. */
    private static void waveRim(VertexConsumer out,PoseStack stack,double outside,double halfWidth,int n,int color){
        outside=Math.min(ShenronPhase5Rules.WAVE_RADIUS,outside);double width=Math.min(halfWidth,outside/2);
        ring(out,stack,outside-width,width,n,0,color);
    }
    public static void armorLockGlint(PoseStack stack,MultiBufferSource buffers,float amount){
        var out=buffers.getBuffer(ShenronVfxGeometry.SILVER);int tint=argb(Math.round(150*amount),0xF4F0FF);
        stack.pushPose();try{stack.mulPose(Axis.XP.rotationDegrees(90));ring(out,stack,.22+.08*(1-amount),.008,16,0,tint);}
        finally{stack.popPose();}
        if(amount>.5)for(int i=0;i<4;i++){
            double a=i*Math.PI/2;Vec3 p=new Vec3(Math.cos(a)*.12,Math.sin(a)*.12,-.01);
            line(out,stack,Vec3.ZERO,p,.006,tint);
        }
    }
}
