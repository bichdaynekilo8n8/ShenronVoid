package com.bich.shenron.client.temporal;

import com.bich.shenron.temporal.TemporalDomain;
import com.bich.shenron.temporal.TemporalDomainClock;
import com.bich.shenron.temporal.TemporalDominion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** World-space clockwork, visible without a tracked caster. All light geometry is client-side. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class TemporalDomainRenderer {
    private TemporalDomainRenderer(){ }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        var fields=TemporalDomain.fields(mc.level);if(fields.isEmpty())return;
        double now=mc.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera=e.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        VertexConsumer out=null;
        for(var f:fields){
            if(!f.charging()&&!f.active(mc.level.getGameTime()))continue;
            double x=f.center().getX()+.5,z=f.center().getZ()+.5,y=f.center().getY()+.12;
            double dx=x-camera.x,dz=z-camera.z;
            if(dx*dx+dz*dz>288D*288D)continue;
            if(!e.getFrustum().isVisible(new AABB(x-130,mc.level.getMinBuildHeight(),z-130,x+130,mc.level.getMaxBuildHeight(),z+130)))continue;
            if(out==null)out=buffers.getBuffer(RenderType.dragonRays());
            PoseStack stack=e.getPoseStack();stack.pushPose();stack.translate(x-camera.x,y-camera.y,z-camera.z);
            double progress=f.charging()?Math.max(0,Math.min(1,(now-f.castStart())/TemporalDomainClock.CAST)):1;
            double envelope=f.charging()?Math.max(0,Math.min(1,(now-f.castStart())/12))
                    :Math.max(0,Math.min(1,(f.activeStart()+TemporalDomainClock.DURATION-now)/8));
            double radius=128*progress*progress*(3-2*progress);
            double age=f.charging()?0:Math.max(0,Math.min(80,now-f.activeStart()));
            double phase=f.charging()?now*.025:(f.activeStart()+age-age*age/160)*.025;
            int color=((int)(145*envelope)<<24)|0xA9E8FF;
            ring(out,stack,128,.10,0,((int)(40*envelope)<<24)|0xA9E8FF,96);
            ring(out,stack,radius,.20,phase,color,96);
            ring(out,stack,radius*.87,.12,-phase,color,96);
            ring(out,stack,radius*.58,.10,phase*.5,((int)(85*envelope)<<24)|0xB49BFF,64);
            ring(out,stack,Math.min(radius,10),.12,-phase,color,48);
            // Thirty-two clock seals around the outer circle.
            for(int i=0;i<32;i++){
                double a=phase+i*Math.PI/16, r=radius*.94;
                double px=Math.cos(a)*r,pz=Math.sin(a)*r;
                double size=i%4==0?1.35:.7;
                tri(out,stack,new Vec3(px-size,.04,pz),new Vec3(px,.04,pz+size),new Vec3(px+size,.04,pz),color);
                tri(out,stack,new Vec3(px-size,.04,pz),new Vec3(px+size,.04,pz),new Vec3(px,.04,pz-size),color);
            }
            for(int i=0;i<12;i++){
                double a=phase+i*Math.PI/6;
                line(out,stack,Math.cos(a)*radius*.60,Math.sin(a)*radius*.60,
                        Math.cos(a)*radius*.83,Math.sin(a)*radius*.83,.12,color);
            }
            line(out,stack,0,0,Math.cos(phase*2)*radius*.76,Math.sin(phase*2)*radius*.76,.35,color);
            line(out,stack,0,0,Math.cos(-phase)*radius*.5,Math.sin(-phase)*radius*.5,.5,color);
            if(!f.charging()){
                double low=mc.level.getMinBuildHeight()-y,high=mc.level.getMaxBuildHeight()-y;
                for(int i=0;i<32;i++){
                    double a=i*Math.PI/16,px=Math.cos(a)*128,pz=Math.sin(a)*128;
                    Vec3 p=new Vec3(px-.10,low,pz),q=new Vec3(px+.10,low,pz);
                    Vec3 r=new Vec3(px-.10,high,pz),s=new Vec3(px+.10,high,pz);
                    int wall=((int)(35*envelope)<<24)|0x8FCFFF;
                    tri(out,stack,p,q,r,wall);tri(out,stack,q,s,r,wall);
                }
            }
            for(int i=0;i<40;i++){
                double a=i*2.39996+phase,r=radius*(.22+.7*((i*17)%41)/41.0),h=.4+Math.sin(now*.035+i)*.18;
                Vec3 p=new Vec3(Math.cos(a)*r,h,Math.sin(a)*r);
                tri(out,stack,p.add(0,.3,0),p.add(-.14,0,0),p.add(.14,0,0),color);
            }
            stack.popPose();
        }
        if(out!=null)buffers.endBatch(RenderType.dragonRays());
    }
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor e){
        var player=Minecraft.getInstance().player;if(player==null||!TemporalDomain.affected(player))return;
        float amount=(float)(.12+.20*(1-TemporalDominion.rate(player)));
        e.setRed(e.getRed()*(1-amount)+.14F*amount);
        e.setGreen(e.getGreen()*(1-amount)+.24F*amount);
        e.setBlue(e.getBlue()*(1-amount)+.42F*amount);
    }
    private static void ring(VertexConsumer out,PoseStack stack,double radius,double width,double angle,int color,int segments){
        if(radius<width)return;
        for(int i=0;i<segments;i++){
            double a=angle+i*Math.PI*2/segments,b=angle+(i+1)*Math.PI*2/segments;
            Vec3 p=new Vec3(Math.cos(a)*(radius-width),0,Math.sin(a)*(radius-width));
            Vec3 q=new Vec3(Math.cos(a)*(radius+width),0,Math.sin(a)*(radius+width));
            Vec3 r=new Vec3(Math.cos(b)*(radius-width),0,Math.sin(b)*(radius-width));
            Vec3 s=new Vec3(Math.cos(b)*(radius+width),0,Math.sin(b)*(radius+width));
            tri(out,stack,p,q,r,color);tri(out,stack,q,s,r,color);
        }
    }
    private static void line(VertexConsumer out,PoseStack stack,double x,double z,double ex,double ez,double width,int color){
        double length=Math.hypot(ex-x,ez-z);if(length<.001)return;
        double dx=-(ez-z)*width/length,dz=(ex-x)*width/length;
        Vec3 p=new Vec3(x+dx,.08,z+dz),q=new Vec3(x-dx,.08,z-dz);
        Vec3 r=new Vec3(ex+dx,.08,ez+dz),s=new Vec3(ex-dx,.08,ez-dz);
        tri(out,stack,p,q,r,color);tri(out,stack,q,s,r,color);
    }
    private static void tri(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,Vec3 c,int color){
        out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
        out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);
        out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
        out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
        out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);
        out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
    }
}
