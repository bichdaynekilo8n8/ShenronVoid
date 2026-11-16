package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.*;
import com.bich.shenron.combat.LindverInvocationRules;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.util.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** One world-space invocation per tracked owner/generation, using real bone captures from both actors. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class LindverInvocationRenderer {
    private static final int SILVER=0xE8E4FF,CYAN=0x78DFFF,PURPLE=0xAE73FF;
    private static final class Encounter {
        final ShenronBossEntity owner;final UUID generation;
        Vec3 h,c,b,normal,previousSite,site;long handFrame=Long.MIN_VALUE,bodyFrame=Long.MIN_VALUE,siteChanged;
        UUID bodyId;
        Encounter(ShenronBossEntity owner){this.owner=owner;generation=owner.getInvocationGeneration();}
    }
    private static final Map<UUID,Encounter> ENCOUNTERS=new LinkedHashMap<>();
    private static ClientLevel level;
    private static long frame;
    private LindverInvocationRenderer() { }
    public static void clear(){ENCOUNTERS.clear();level=null;}
    public static void reloadListeners(RegisterClientReloadListenersEvent event){event.registerReloadListener((ResourceManagerReloadListener)manager->clear());}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();}
    @SubscribeEvent public static void before(RenderFrameEvent.Pre event){frame++;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(level!=mc.level){clear();level=mc.level;}
        if(mc.level==null||mc.player==null){clear();return;}if(mc.isPaused())return;
        Vec3 camera=mc.gameRenderer.getMainCamera().getPosition();
        var bosses=mc.level.getEntitiesOfClass(ShenronBossEntity.class,new AABB(camera,camera).inflate(128),
                b->b.isAlive()&&!b.isRemoved()&&!b.isShadowClone()&&b.isPhaseFourSummoning()&&b.distanceToSqr(camera)<=128*128);
        bosses.sort(Comparator.comparingDouble(b->b.distanceToSqr(camera)));var keep=new HashSet<UUID>();
        for(var owner:bosses.subList(0,Math.min(3,bosses.size()))){
            keep.add(owner.getUUID());Encounter old=ENCOUNTERS.get(owner.getUUID());
            if(old==null||old.owner!=owner||!old.generation.equals(owner.getInvocationGeneration()))ENCOUNTERS.put(owner.getUUID(),new Encounter(owner));
        }
        ENCOUNTERS.keySet().removeIf(id->!keep.contains(id));
    }
    public static void anchors(Entity actor,Vec3 hand,Vec3 chest,Vec3 normal){
        if(actor instanceof ShenronBossEntity owner){
            Encounter e=ENCOUNTERS.get(owner.getUUID());if(e==null||e.owner!=owner)return;
            e.h=hand;e.c=chest;e.normal=normal;e.handFrame=frame;
        }else if(actor instanceof LindverEntity body){
            ShenronBossEntity owner=body.getInvocationOwner();if(owner==null)return;
            Encounter e=ENCOUNTERS.get(owner.getUUID());if(e==null||owner.getInvocationBody()!=body)return;
            e.b=chest;e.bodyId=body.getUUID();e.bodyFrame=frame;
        }
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera=event.getCamera().getPosition();var stack=event.getPoseStack();var buffers=mc.renderBuffers().bufferSource();boolean drew=false;
        for(Encounter e:ENCOUNTERS.values()){
            var owner=e.owner;if(!owner.isAlive()||owner.isRemoved()||!owner.isPhaseFourSummoning())continue;
            double t=owner.getCinematicTicks(partial);if(t>=140)continue;
            var body=owner.getInvocationBody();
            boolean materializing=owner.getPhaseFourLindverUUID()!=null;
            Vec3 site=body!=null?body.getPosition(partial):owner.getInvocationGround()==null?null:Vec3.atBottomCenterOf(owner.getInvocationGround());
            if(!Objects.equals(site,e.site)){
                // Before spawn the site is stable; a replacement closes before the new aperture opens.
                if(e.site==null||site==null||e.site.distanceToSqr(site)>.01){e.previousSite=e.site;e.siteChanged=mc.level.getGameTime();}
                e.site=site;
            }
            int q=2-mc.options.particles().get().getId();double d=owner.distanceToSqr(camera);
            q=Math.min(q,d>64*64?0:d>32*32?1:2);int n=q==2?48:q==1?24:12;
            stack.pushPose();try{
                stack.translate(-camera.x,-camera.y,-camera.z);var out=buffers.getBuffer(SILVER_MATERIAL());drew=true;
                double siteAge=mc.level.getGameTime()-e.siteChanged+partial;
                if(e.previousSite!=null&&siteAge<6&&event.getFrustum().isVisible(new AABB(e.previousSite,e.previousSite).inflate(4)))
                    portal(out,stack,e.previousSite,t,owner.yBodyRot,n,q,materializing,1-LindverInvocationRules.smooth(siteAge/6));
                if(site!=null&&site.distanceToSqr(camera)<128*128&&event.getFrustum().isVisible(new AABB(site,site).inflate(4)))
                    portal(out,stack,site,t,owner.yBodyRot,n,q,materializing,e.previousSite==null?1:LindverInvocationRules.smooth((siteAge-6)/6));
                double ownerAlpha=LindverInvocationRules.ownerAlpha(t);
                if(e.handFrame==frame&&e.c!=null){
                    ringAt(out,stack,e.c,.10+.12*LindverInvocationRules.smooth(t/100),.012,n,.65*ownerAlpha,SILVER,true,owner.yBodyRot);
                    if(e.h!=null&&e.normal!=null){
                        stack.pushPose();try{
                            stack.translate(e.h.x,e.h.y,e.h.z);
                            stack.mulPose(new org.joml.Quaternionf().rotationTo(0,1,0,(float)e.normal.x,(float)e.normal.y,(float)e.normal.z));
                            ring(out,stack,.20+.15*LindverInvocationRules.smooth(t/100),.018,n,0,color(.7*ownerAlpha,CYAN));
                        }finally{stack.popPose();}
                    }
                }
                Vec3 endpoint=null;
                if(body==null&&owner.getPhaseFourLindverUUID()==null&&site!=null)endpoint=site.add(0,1.65,0);
                if(body!=null&&e.bodyFrame==frame&&body.getUUID().equals(e.bodyId)){
                    endpoint=e.b;
                    if(site!=null&&e.b!=null)endpoint=site.add(0,1.65,0).lerp(e.b,LindverInvocationRules.smooth((t-100)/4));
                }
                if(e.handFrame==frame&&e.h!=null&&endpoint!=null){
                    double alpha=LindverInvocationRules.smooth((t-40)/20)*(1-LindverInvocationRules.smooth((t-120)/18));
                    if(alpha>0&&event.getFrustum().isVisible(new AABB(e.h,endpoint).inflate(2)))link(out,stack,e.h,endpoint,t,q,alpha);
                }
            }finally{stack.popPose();}
        }
        if(drew)buffers.endBatch(SILVER_MATERIAL());
    }
    private static net.minecraft.client.renderer.RenderType SILVER_MATERIAL(){return ShenronVfxGeometry.SILVER;}
    private static void ringAt(VertexConsumer out,PoseStack stack,Vec3 at,double r,double w,int n,double alpha,int rgb,boolean vertical,float yaw){
        stack.pushPose();try{stack.translate(at.x,at.y,at.z);if(vertical){stack.mulPose(Axis.YP.rotationDegrees(180-yaw));stack.mulPose(Axis.XP.rotationDegrees(90));}
            ring(out,stack,r,w,n,0,color(alpha,rgb));
        }finally{stack.popPose();}
    }
    private static void portal(VertexConsumer out,PoseStack stack,Vec3 at,double t,float yaw,int n,int q,boolean body,double visibility){
        double arrival=LindverInvocationRules.smooth((t-20)/12),growth=LindverInvocationRules.smooth((t-20)/20),fade=body?1-LindverInvocationRules.smooth((t-124)/16):1;
        double alpha=visibility*arrival*fade;if(alpha<=0)return;
        stack.pushPose();try{
            double radius=.3+2.3*growth;
            stack.translate(at.x,at.y+.035,at.z);ring(out,stack,radius,.0275,n,0,color(.62*alpha,PURPLE));
            ring(out,stack,1.9*radius/2.6,.0175,n,-t*.02,color(.60*alpha,SILVER));
            int glyphs=q==2?36:q==1?24:12;
            for(int i=0;i<Math.ceil(glyphs*growth);i++){
                double a=i*Math.PI*2/glyphs+t*.012,r=(i<glyphs*2/3?2.45:1.8)*radius/2.6;
                Vec3 p=new Vec3(Math.cos(a)*r,.006,Math.sin(a)*r),radial=new Vec3(Math.cos(a)*.09,0,Math.sin(a)*.09),side=new Vec3(-Math.sin(a)*.075,0,Math.cos(a)*.075);
                line(out,stack,p.add(radial),p.add(side),.007,color(.65*alpha,SILVER));line(out,stack,p.add(side),p.subtract(radial),.007,color(.65*alpha,SILVER));
            }
            for(int i=0;i<2;i++){
                double rise=LindverInvocationRules.smooth((t-(i==0?40:60))/20);
                stack.pushPose();try{stack.translate(0,i==0?.315:1.065,0);stack.mulPose(Axis.ZP.rotationDegrees(i==0?18:-28));
                    ring(out,stack,(i==0?2.25:1.8)*rise,.018,n,t*(i==0?.0157:-.0227),color(alpha*rise*(i==0?.45:.3),i==0?PURPLE:CYAN));
                }finally{stack.popPose();}
            }
            double open=LindverInvocationRules.aperture(t,body);if(open<=0)return;
            stack.translate(0,1.615,0);stack.mulPose(Axis.YP.rotationDegrees(180-yaw));
            // Vector vortex, no missing PNG, no fake body: the real Lindver owns silhouette and opacity.
            Vec3 center=Vec3.ZERO,last=null;
            for(int i=0;i<=n;i++){
                double a=i*Math.PI*2/n;Vec3 p=new Vec3(Math.cos(a)*1.5*open,Math.sin(a)*1.8*open,0);
                if(last!=null){tri(out,stack,center,last,p,color(.16*alpha,0x130E24));tri(out,stack,p,last,center,color(.16*alpha,0x130E24));
                    line(out,stack,last,p,.025,color(.65*alpha,0xB58BFF));}
                last=p;
            }
            for(int i=0;i<n;i++){
                double a=t*.035+i*Math.PI*4/n,r=.12+1.2*i/n;
                Vec3 a0=new Vec3(Math.cos(a)*r*open,Math.sin(a)*r*1.2*open,.012),b0=new Vec3(Math.cos(a+.12)*r*open,Math.sin(a+.12)*r*1.2*open,.012);
                line(out,stack,a0,b0,.008,color(.35*alpha,PURPLE));
            }
        }finally{stack.popPose();}
    }
    private static void link(VertexConsumer out,PoseStack stack,Vec3 a,Vec3 b,double t,int q,double alpha){
        Vec3 delta=b.subtract(a);double distance=delta.length();if(distance<.15)return;
        Vec3 direction=delta.scale(1/distance),basis=direction.cross(Math.abs(direction.y)>.95?new Vec3(1,0,0):new Vec3(0,1,0)).normalize(),up=direction.cross(basis).normalize();
        double h=Math.clamp(distance*.12,.3,2);Vec3 c=a.add(delta.scale(.30)).add(0,h,0),d=a.add(delta.scale(.70)).add(0,h,0);
        int n=q==0?16:q==1?24:Math.clamp((int)(distance*2),16,48);Vec3[] previous={a,a,a};
        for(int i=1;i<=n;i++){
            double u=i/(double)n,v=1-u;Vec3 p=a.scale(v*v*v).add(c.scale(3*v*v*u)).add(d.scale(3*v*u*u)).add(b.scale(u*u*u));
            line(out,stack,previous[0],p,.025, color(.8*alpha,SILVER));previous[0]=p;
            if(q>0)for(int j=1;j<=2;j++){
                double angle=t*.1+u*Math.PI*4+j*Math.PI,r=.16*Math.sin(u*Math.PI);
                Vec3 strand=p.add(basis.scale(Math.cos(angle)*r)).add(up.scale(Math.sin(angle)*r));
                line(out,stack,previous[j],strand,.04, color(.45*alpha,j==1?PURPLE:CYAN));previous[j]=strand;
            }
        }
    }
}
