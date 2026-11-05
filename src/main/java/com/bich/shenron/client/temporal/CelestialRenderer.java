package com.bich.shenron.client.temporal;

import com.bich.shenron.combat.CelestialAnnihilation;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

/** Original spherical mesh, authored textures and staged cosmic optics; no client-side block edits. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class CelestialRenderer {
    private static final ResourceLocation PLANET=ResourceLocation.fromNamespaceAndPath("shenronvoid","textures/effect/celestial_planet.png");
    private static final ResourceLocation PORTAL=ResourceLocation.fromNamespaceAndPath("shenronvoid","textures/effect/celestial_portal.png");
    private CelestialRenderer(){ }
    private static double smooth(double x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        double now=mc.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);var camera=e.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();boolean drew=false;
        for(var scene:CelestialAnnihilation.scenes(mc.level)){
            double age=now-scene.start();if(age<0||age>=600)continue;
            double x=scene.center().getX()+.5,y=scene.center().getY()+.5,z=scene.center().getZ()+.5;
            if(Math.hypot(camera.x-x,camera.z-z)>768)continue;
            drew=true;PoseStack stack=e.getPoseStack();stack.pushPose();stack.translate(x-camera.x,y-camera.y,z-camera.z);
            if(age<280){
                stack.pushPose();stack.translate(0,420,0);stack.mulPose(Axis.YP.rotation((float)(age*.003)));
                double radius=150*smooth(age/100),alpha=1-smooth((age-240)/40);
                var out=buffers.getBuffer(RenderType.entityTranslucentEmissive(PORTAL));
                textured(out,stack,-radius,0,-radius,0,0,0,-1,0,(int)(255*alpha),1);
                textured(out,stack,-radius,0,radius,0,1,0,-1,0,(int)(255*alpha),1);
                textured(out,stack,radius,0,radius,1,1,0,-1,0,(int)(255*alpha),1);
                textured(out,stack,radius,0,-radius,1,0,0,-1,0,(int)(255*alpha),1);
                textured(out,stack,radius,.02,-radius,1,0,0,1,0,(int)(255*alpha),1);
                textured(out,stack,radius,.02,radius,1,1,0,1,0,(int)(255*alpha),1);
                textured(out,stack,-radius,.02,radius,0,1,0,1,0,(int)(255*alpha),1);
                textured(out,stack,-radius,.02,-radius,0,0,0,1,0,(int)(255*alpha),1);stack.popPose();
            }
            if(age>=90&&age<248){
                double drop=Math.pow(Math.max(0,Math.min(1,(age-160)/80)),2),r=96*smooth((age-90)/55),height=360*(1-drop)+96*drop;
                stack.pushPose();stack.translate(0,height,0);stack.mulPose(Axis.YP.rotation((float)(age*.007)));stack.mulPose(Axis.ZP.rotationDegrees(17));
                var out=buffers.getBuffer(RenderType.entityTranslucentEmissive(PLANET));int alpha=(int)(255*(1-smooth((age-240)/8)));
                int latitude=24,longitude=48;
                for(int a=0;a<latitude;a++)for(int b=0;b<longitude;b++){
                    sphere(out,stack,r,a/(double)latitude,b/(double)longitude,alpha);
                    sphere(out,stack,r,(a+1)/(double)latitude,b/(double)longitude,alpha);
                    sphere(out,stack,r,(a+1)/(double)latitude,(b+1)/(double)longitude,alpha);
                    sphere(out,stack,r,a/(double)latitude,(b+1)/(double)longitude,alpha);
                }stack.popPose();
            }
            var glow=buffers.getBuffer(RenderType.dragonRays());
            if(age<240){
                double build=smooth(age/100),r=145*build;
                ring(glow,stack,r,1.3,420,age*.005,0xA9A383FF);
                ring(glow,stack,r*.82,.65,420.3,-age*.008,0xB9D2EFFF);
                for(int i=0;i<36;i++){
                    double a=i*Math.PI/18+age*.005,px=Math.cos(a)*r,pz=Math.sin(a)*r;
                    tri(glow,stack,new Vec3(px-1,420,pz),new Vec3(px,423,pz),new Vec3(px+1,420,pz),0xCFCB9AFF);
                }
            }else{
                double t=age-240,fade=1-smooth(t/360),radius=256*smooth(t/180);
                ring(glow,stack,radius,2.8,.35,0,((int)(225*fade)<<24)|0xD8DCFF);
                ring(glow,stack,Math.min(256,radius*.86),1.2,1.2,0,((int)(180*fade)<<24)|0xA67FFF);
                ring(glow,stack,Math.min(256,radius*1.13),.7,2.2,0,((int)(140*fade)<<24)|0xFFF0CF);
                // A finite flash-column and forty-eight radial rays: no thousands of particle entities.
                for(int i=0;i<48;i++){
                    double a=i*Math.PI/24,r=256*smooth(t/90),h=180*Math.sin(Math.min(1,t/120)*Math.PI)*(1-smooth(t/250));
                    Vec3 p=new Vec3(Math.cos(a)*r,0,Math.sin(a)*r);
                    tri(glow,stack,new Vec3(0,Math.max(2,h),0),p.add(-1,0,0),p.add(1,0,0),((int)(70*fade)<<24)|0xA0A8FF);
                }
            }
            stack.popPose();
        }
        if(drew){buffers.endBatch(RenderType.entityTranslucentEmissive(PORTAL));buffers.endBatch(RenderType.entityTranslucentEmissive(PLANET));buffers.endBatch(RenderType.dragonRays());}
    }
    private static void sphere(VertexConsumer out,PoseStack stack,double radius,double v,double u,int alpha){
        double lat=v*Math.PI,lon=u*Math.PI*2,x=Math.sin(lat)*Math.cos(lon),y=Math.cos(lat),z=Math.sin(lat)*Math.sin(lon);
        double shade=.28+.72*Math.max(0,x*.35+y*.75-z*.55);
        textured(out,stack,x*radius,y*radius,z*radius,u,v,x,y,z,alpha,Math.min(1,shade));
    }
    private static void textured(VertexConsumer out,PoseStack stack,double x,double y,double z,double u,double v,double nx,double ny,double nz,int a,double shade){
        int c=(int)(255*shade);out.addVertex(stack.last(),(float)x,(float)y,(float)z).setColor(c,c,c,a).setUv((float)u,(float)v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(stack.last(),(float)nx,(float)ny,(float)nz);
    }
    private static void ring(VertexConsumer out,PoseStack stack,double r,double w,double y,double phase,int color){
        if(r<w)return;for(int i=0;i<128;i++){
            double a=phase+i*Math.PI/64,b=phase+(i+1)*Math.PI/64;
            Vec3 p=new Vec3(Math.cos(a)*(r-w),y,Math.sin(a)*(r-w)),q=new Vec3(Math.cos(a)*(r+w),y,Math.sin(a)*(r+w));
            Vec3 s=new Vec3(Math.cos(b)*(r-w),y,Math.sin(b)*(r-w)),t=new Vec3(Math.cos(b)*(r+w),y,Math.sin(b)*(r+w));
            tri(out,stack,p,q,s,color);tri(out,stack,q,t,s,color);
        }
    }
    private static void tri(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,Vec3 c,int color){
        out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
        out.addVertex(stack.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);out.addVertex(stack.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);out.addVertex(stack.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
    }
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;double now=mc.level.getGameTime()+e.getPartialTick();
        for(var s:CelestialAnnihilation.scenes(mc.level)){
            double t=now-s.start()-240,d=mc.player.position().distanceTo(Vec3.atCenterOf(s.center()));
            if(t<0||t>160||d>512)continue;double amount=2.2*Math.exp(-t/38)*(1-d/512);
            e.setPitch(e.getPitch()+(float)(Math.sin(now*1.7)*amount));e.setYaw(e.getYaw()+(float)(Math.sin(now*1.3)*amount*.6));
        }
    }
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor e){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        for(var s:CelestialAnnihilation.scenes(mc.level)){
            double age=mc.level.getGameTime()+e.getPartialTick()-s.start();if(age<0||age>=600||mc.player.position().distanceToSqr(Vec3.atCenterOf(s.center()))>512*512)continue;
            float amount=(float)(.30*smooth(age/80)*(1-smooth((age-260)/340)));
            e.setRed(e.getRed()*(1-amount)+.07F*amount);e.setGreen(e.getGreen()*(1-amount)+.035F*amount);e.setBlue(e.getBlue()*(1-amount)+.16F*amount);
        }
    }
}
