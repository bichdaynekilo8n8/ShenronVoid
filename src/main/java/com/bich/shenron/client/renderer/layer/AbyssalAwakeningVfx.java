package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShenronVfxGeometry;
import com.bich.shenron.combat.AbyssalAwakeningRules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.*;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;
import java.util.*;
import java.lang.Math;
import static com.bich.shenron.combat.AbyssalAwakeningRules.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** P3-only mesh track. No effect entities, gameplay callbacks, packets or wall-clock timers. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class AbyssalAwakeningVfx extends GeoRenderLayer<ShenronBossEntity> {
    private static final class Observed {
        final ShenronBossEntity boss;
        final Vec3[] pulses=new Vec3[5];
        double last=-1;int tier,quality;
        Observed(ShenronBossEntity b){boss=b;tier=-1;}
    }
    private static final Map<UUID,Observed> DETAILS=new LinkedHashMap<>();
    private static long generation;
    private static final double[] SPIN={.020,-.027,.016}, PRECESSION={.10,-.13,.08}, RADII={1,1.35,1.7};
    private static final float[] TILT_X={12,68,-62},TILT_Z={0,28,-34};
    private static final int[] COLORS={PURPLE,VIOLET,BLUE};
    private static final double[] OUTER_ALPHA={.48,.40,.38},INNER_ALPHA={.32,.28,.25},GLYPH_ALPHA={.68,.62,.56};
    private static ClientLevel level;
    private final DeferredBoneRender deferred;
    private Frame frame;
    private static final class Frame {
        final UUID owner;final Matrix4f inverse;final double t,s;final float yaw;final Vec3 world;final Observed observed;
        Vec3 body,chest,right,left;
        Frame(ShenronBossEntity boss,float partial,PoseStack stack,Observed observed){
            owner=boss.getUUID();inverse=new Matrix4f(stack.last().pose()).invert();
            t=boss.getCinematicTicks(partial);s=1.2*boss.getScale();yaw=boss.yBodyRot;world=boss.getPosition(partial);this.observed=observed;
        }
    }
    public AbyssalAwakeningVfx(GeoRenderer<ShenronBossEntity> renderer,DeferredBoneRender deferred){super(renderer);this.deferred=deferred;}
    public static void clear(){DETAILS.clear();level=null;generation++;}
    public static long generation(){return generation;}
    public static void reloadListeners(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)manager->clear());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(level!=mc.level){clear();level=mc.level;}
        if(mc.level==null||mc.player==null){clear();return;}if(mc.isPaused())return;
        Vec3 camera=mc.gameRenderer.getMainCamera().getPosition();
        var candidates=mc.level.getEntitiesOfClass(ShenronBossEntity.class,new AABB(camera,camera).inflate(100),
                b->b.isAlive()&&!b.isRemoved()&&!b.isInvisible()&&!b.isShadowClone()&&b.isPhase3Awakening());
        candidates.sort(Comparator.comparingDouble(b->b.distanceToSqr(camera)));
        var keep=new HashSet<UUID>();int rank=0;
        for(var b:candidates){
            Observed old=DETAILS.get(b.getUUID());
            int tier=distanceTier(Math.sqrt(b.distanceToSqr(camera)),old==null?-1:old.tier);
            if(tier<0)continue;if(rank>=3)break;
            Observed state=old==null||old.boss!=b?new Observed(b):old;
            state.tier=tier;state.quality=rank++==2?0:Math.min(tier,2-mc.options.particles().get().getId());
            DETAILS.put(b.getUUID(),state);keep.add(b.getUUID());
        }
        DETAILS.keySet().removeIf(id->!keep.contains(id));
    }
    public void begin(ShenronBossEntity b,float partial,PoseStack stack,MultiBufferSource buffers){
        frame=null;Observed observed=DETAILS.get(b.getUUID());
        if (!CinematicRenderPipeline.mainView()) return;
        if(!b.isPhase3Awakening()||observed==null||observed.boss!=b)return;
        Frame captured=new Frame(b,partial,stack,observed);frame=captured;
        deferred.enqueue(stack,pose->draw(b,captured,pose,buffers));
    }
    @Override public void renderForBone(PoseStack stack,ShenronBossEntity boss,GeoBone bone,RenderType type,
            MultiBufferSource buffers,VertexConsumer consumer,float partial,int light,int overlay){
        Frame f=frame;if(f==null||!f.owner.equals(boss.getUUID()))return;
        switch(bone.getName()){
            case "body"->{if(f.body==null){f.body=anchor(stack,bone,f,0,6,0);f.chest=anchor(stack,bone,f,0,7,-8);}}
            case "right_hand"->{if(f.right==null)f.right=anchor(stack,bone,f,0,-.75F,-2.25F);}
            case "left_hand"->{if(f.left==null)f.left=anchor(stack,bone,f,0,-.75F,-2.25F);}
            default->{ }
        }
    }
    private static Vec3 anchor(PoseStack stack,GeoBone bone,Frame f,float x,float y,float z){
        stack.pushPose();try{
            RenderUtil.translateToPivotPoint(stack,bone);
            Vector3f p=stack.last().pose().transformPosition(x/16,y/16,z/16,new Vector3f());
            f.inverse.transformPosition(p);return new Vec3(p.x,p.y,p.z);
        }finally{stack.popPose();}
    }
    /** Counts both faces of each primitive; two Full caps plus one Low cap stay below 8192. */
    private static final class Mesh {
        final VertexConsumer out;final PoseStack stack;int remaining;
        Mesh(MultiBufferSource buffers,PoseStack stack,int quality){out=buffers.getBuffer(ShenronVfxGeometry.SILVER);this.stack=stack;remaining=triangleCap(quality);}
        void shard(Vec3 center,Vec3 axis,Vec3 side,double radius,double width,double alpha){
            if(alpha<=0||remaining<4)return;remaining-=4;
            Vec3 a=center.add(axis.scale(radius)),b=center.subtract(axis.scale(radius)),
                    c=center.add(side.scale(width)),d=center.subtract(side.scale(width));int tint=color(alpha,SILVER);
            ShenronVfxGeometry.tri(out,stack,a,c,b,tint);ShenronVfxGeometry.tri(out,stack,a,b,d,tint);
            ShenronVfxGeometry.tri(out,stack,b,c,a,tint);ShenronVfxGeometry.tri(out,stack,d,b,a,tint);
        }
        void line(Vec3 a,Vec3 b,double width,double alpha,int rgb){
            if(alpha<=0||remaining<4)return;remaining-=4;ShenronVfxGeometry.line(out,stack,a,b,width,color(alpha,rgb));
        }
        void ring(Vec3 p,double radius,double width,int n,double alpha,int rgb){
            if(alpha<=0||remaining<4*n)return;remaining-=4*n;stack.pushPose();try{
                stack.translate(p.x,p.y,p.z);ShenronVfxGeometry.ring(out,stack,radius,width,n,0,color(alpha,rgb));
            }finally{stack.popPose();}
        }
    }
    private static double theta(int i,double t){return SPIN[i]*(spinTime(t)-(72+24*i))+i*Math.PI/3;}
    private static Matrix4f plane(int i,double t,float yaw){
        float deg=(float)(Math.PI/180),pre=(float)(PRECESSION[i]*(spinTime(t)-120));
        return new Matrix4f().rotateY((180-yaw+pre)*deg).rotateZ(TILT_Z[i]*deg).rotateX(TILT_X[i]*deg);
    }
    private static Vec3 point(Matrix4f plane,double angle,double r){
        Vector3f v=plane.transformPosition((float)(r*Math.cos(angle)),0,(float)(r*Math.sin(angle)),new Vector3f());
        return new Vec3(v.x,v.y,v.z);
    }
    private static Vec3 frontPoint(Frame f,int i,double angle,Vec3 front){
        Matrix4f p=plane(i,f.t,f.yaw);
        double center=Math.atan2(point(p,Math.PI/2,1).dot(front),point(p,0,1).dot(front));
        // Continuous motion confined to the front half; flipping a rear point by pi caused ribbon jumps.
        return f.body.add(point(p,center+1.35*Math.sin(angle-center),radius(f.t)*f.s*RADII[i]));
    }
    private static void draw(ShenronBossEntity b,Frame f,PoseStack stack,MultiBufferSource buffers){
        if(!b.isPhase3Awakening()||b.isRemoved()||f.body==null||f.chest==null||f.right==null||f.left==null||f.t>=400)return;
        double t=f.t,s=f.s;Observed observed=f.observed;
        if(t<observed.last){Arrays.fill(observed.pulses,null);observed.last=-1;}
        Vec3 world=f.world;
        for(int i=0;i<PULSES.length;i++){
            int onset=PULSES[i];
            // Only an onset actually crossed by this renderer gets a world snapshot. Late join never fabricates one.
            if(observed.last>=0&&observed.last<onset&&t>=onset&&t-onset<=2)observed.pulses[i]=world.add(f.body);
        }
        observed.last=t;
        int q=observed.quality,n=q==2?64:q==1?32:16;
        Mesh mesh=new Mesh(buffers,stack,q);
        Vec3 front=Vec3.directionFromRotation(0,b.yBodyRot),side=front.cross(new Vec3(0,1,0));
        // Two early open strokes, then exactly three paired-rim seals.
        if(q>0&&t<72)for(int i=0;i<2;i++)arc(mesh,f.chest,plane(i,t,f.yaw),.55*s,.7,Math.PI*.8,8,.008*s,.18*e(t,24,40,60,72),PURPLE);
        for(int i=0;i<3;i++){
            double gain=ringGain(t,i);if(gain<=0)continue;
            Matrix4f p=plane(i,t,f.yaw);double r=radius(t)*s*RADII[i],spin=theta(i,t);
            int rgb=COLORS[i];
            // Three exact six-degree gaps, even at sixteen segments; never rely on a midpoint landing in a gap.
            for(int sector=0;sector<3;sector++){
                int count=n/3+(sector<n%3?1:0);double begin=spin+sector*2*Math.PI/3+Math.PI/60,length=2*Math.PI/3-Math.PI/30;
                for(int j=0;j<count;j++)mesh.line(f.body.add(point(p,begin+length*j/count,r)),
                        f.body.add(point(p,begin+length*(j+1)/count,r)),.0225*s,gain*OUTER_ALPHA[i],rgb);
            }
            for(int j=0;j<n;j++){
                double a=j*2*Math.PI/n;
                mesh.line(f.body.add(point(p,a,.94*r)),f.body.add(point(p,a+2*Math.PI/n,.94*r)),.0075*s,gain*INNER_ALPHA[i],SILVER);
            }
            int glyphs=q==2?12:q==1?6:0;
            for(int j=0;j<glyphs;j++){
                double a=spin+j*2*Math.PI/glyphs;Vec3 center=f.body.add(point(p,a,.97*r));
                Vec3 tangent=point(p,a+Math.PI/2,.08*s),radial=point(p,a,.08*s);
                mesh.line(center.subtract(tangent),center.add(tangent),.006*s,gain*GLYPH_ALPHA[i],SILVER);
                mesh.line(center.subtract(radial),center.add(radial),.006*s,gain*.5,SILVER);
            }
        }
        if(q>0){
            int count=t<200?2:q==2?4:2,steps=q==2?16:12;
            double a=t<200?.35*e(t,72,88,184,200):.52*e(t,200,216,324,344);
            for(int i=0;i<count&&a>0;i++){
                Vec3 start=t<200?(i==0?f.right:f.left):frontPoint(f,i%3,theta(i%3,t)+i*Math.PI/2,front);
                Vec3 end=t<200?frontPoint(f,i%3,theta(i%3,t),front):f.chest;
                Vec3 c1=start.add(front.scale(.35*s)),c2=t<200?end.add(front.scale(.35*s)):
                        f.chest.add(side.scale((i%2==0?1:-1)*.35*s)).add(0,.20*s,0).add(front.scale(.45*s));
                double trim=t>332?h((t-332)/12):0;
                Vec3 last=bezier(start,c1,c2,end,trim);
                for(int j=1;j<=steps;j++){
                    double u=trim+(1-trim)*j/steps;Vec3 next=bezier(start,c1,c2,end,u);
                    double crest=((t-200)/24+i/4D)%1;
                    double alpha=t>=200&&Math.abs(u-crest)<.08?Math.min(.70,a+.18):a;
                    mesh.line(last,next,(t<200?.0125:.0175-.0115*u)*s,alpha,i%2==0?SILVER:BLUE);last=next;
                }
            }
            for(int onset:BOLTS){
                double age=t-onset;if(age<0||age>=4)continue;
                int countBolts=Math.min(q==2?3:2,onset==80||onset==180||onset==300?3:2);
                for(int i=0;i<countBolts;i++){
                    Vec3 source=i==0?f.right:i==1?f.left:frontPoint(f,0,theta(0,t),front),end=f.chest;
                    if(onset>=360){source=f.chest;end=frontPoint(f,i%3,i*Math.PI*.7,front);}
                    Vec3 delta=end.subtract(source);if(delta.length()>4.5*s)end=source.add(delta.normalize().scale(4.5*s));
                    long seed=b.getUUID().getLeastSignificantBits()^b.getUUID().getMostSignificantBits()^onset*719L^i*31L;
                    bolt(mesh,source,end,seed,12,.011*s,.12*s,.78*(1-age/4),WHITE);
                    int branches=q==2?2:1;
                    for(int k=0;k<branches;k++){
                        Vec3 branch=source.lerp(end,k==0?.25:.60),tip=branch.add(side.scale((k==0?1:-1)*.5*s)).add(0,.2*s,0);
                        bolt(mesh,branch,tip,seed+k+1,6,.005*s,.045*s,.42*(1-age/4),VIOLET);
                    }
                }
            }
            double major=curve(t,224,1.3,300,1.1,332,.65,344,.48,360,.48,368,1.8,376,1.8)*s;
            for(int i=0;i<2;i++){
                Matrix4f p=new Matrix4f().rotateY((float)Math.toRadians((i==0?1:-1)*.4*(t-224)))
                        .rotateX((float)Math.toRadians(i==0?65:-55)).rotateZ((float)Math.toRadians(i==0?20:-35));
                double alpha=e(t,224,248,368,376);int arcSteps=q==2?32:16;
                for(int j=0;j<arcSteps;j++){
                    double a0=i*Math.PI+j*Math.toRadians(160)/arcSteps,a1=i*Math.PI+(j+1)*Math.toRadians(160)/arcSteps;
                    Vec3 a0p=ellipse(p,a0,major).add(f.chest),a1p=ellipse(p,a1,major).add(f.chest);
                    mesh.line(a0p,a1p,.035*s,.24*alpha,ABYSS);
                    mesh.line(a0p,a1p,.0075*s,.32*alpha,VIOLET);
                    if(j%8==0){Vec3 v=ellipse(p,a0-.012*spinTime(t),major).add(f.chest);
                        mesh.line(v,v.add(0,.06*s,0),.004*s,.4*alpha,SILVER);}
                }
            }
        }
        double core=coreRadius(t)*s,alpha=coreAlpha(t);
        mesh.shard(f.chest,front,side,core,.035*s,alpha);
        mesh.shard(f.chest,side,new Vec3(0,1,0),core,.035*s,alpha);
        mesh.shard(f.chest,new Vec3(0,1,0),front,core,.035*s,alpha);
        for(int i=0;i<PULSES.length;i++){
            int onset=PULSES[i];if(!pulseAlive(t,onset)||observed.pulses[i]==null||q==0&&onset!=360)continue;
            double age=t-onset,life=onset==360?32:onset==384?16:12,u=age/life;
            double r=onset==360?10:onset==384?6:i==0?3:i==1?4:5;
            mesh.ring(observed.pulses[i].subtract(world),(onset>=360?.5:.35)*s+r*s*out(u),
                    s*((onset==360?.09:onset==384?.04:.055)*(1-u)+.012*u)/2,n,
                    (onset==360?.65:onset==384?.32:.46)*(1-u)*(1-u),SILVER);
        }
    }
    private static Vec3 bezier(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double u){double v=1-u;return a.scale(v*v*v).add(b.scale(3*v*v*u)).add(c.scale(3*v*u*u)).add(d.scale(u*u*u));}
    private static Vec3 ellipse(Matrix4f p,double a,double r){Vector3f v=p.transformPosition((float)(r*Math.cos(a)),0,(float)(.65*r*Math.sin(a)),new Vector3f());return new Vec3(v.x,v.y,v.z);}
    private static void arc(Mesh mesh,Vec3 c,Matrix4f p,double r,double start,double length,int n,double width,double a,int rgb){
        for(int j=0;j<n;j++)mesh.line(c.add(point(p,start+length*j/n,r)),c.add(point(p,start+length*(j+1)/n,r)),width,a,rgb);
    }
    private static void bolt(Mesh mesh,Vec3 a,Vec3 b,long seed,int n,double width,double jitter,double alpha,int rgb){
        if(alpha<=0||mesh.remaining<4*n)return;mesh.remaining-=4*n;
        ShenronVfxGeometry.boundedBolt(mesh.out,mesh.stack,a,b,seed,n,width,jitter,color(alpha,rgb));
    }
}
