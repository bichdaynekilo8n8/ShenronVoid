package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.ShenronVfxGeometry;
import com.bich.shenron.combat.SilverAwakeningReceipt;
import com.bich.shenron.combat.SilverAwakeningRules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;
import java.util.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.ring;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.line;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.shortBolt;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.combat.SilverAwakeningRules.*;

/** One bounded Silver track. Anchors come from the animated bone walk, not guessed body heights. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class SilverAwakeningVfx extends GeoRenderLayer<ShenronBossEntity> {
    private static final class Observed {
        final ShenronBossEntity boss;final float since;final Vec3 ground;boolean sight;
        Observed(ShenronBossEntity boss,float since,Vec3 ground){this.boss=boss;this.since=since;this.ground=ground;}
    }
    private static final Map<UUID,Observed> DETAILS=new LinkedHashMap<>();
    private static final Set<UUID> VISUAL_BUDGET=new HashSet<>();
    private static ClientLevel level;
    private final DeferredBoneRender deferred;
    private Frame frame;
    private static final class Frame {
        final UUID owner;final Matrix4f inverse;final double t,s;final int quality;
        Vec3 chest,body,right,left;
        Frame(ShenronBossEntity b,float partial,PoseStack stack,int quality){
            owner=b.getUUID();inverse=new Matrix4f(stack.last().pose()).invert();
            t=b.getCinematicTicks(partial);s=1.2*b.getScale();this.quality=quality;
        }
    }
    public SilverAwakeningVfx(GeoRenderer<ShenronBossEntity> renderer,DeferredBoneRender deferred){super(renderer);this.deferred=deferred;}
    public static void tick(Minecraft mc){
        if(level!=mc.level){clear();level=mc.level;}
        if(mc.level==null||mc.player==null){clear();return;}
        if(mc.isPaused())return;
        Vec3 viewer=mc.gameRenderer.getMainCamera().getEntity()==null?mc.player.position():mc.gameRenderer.getMainCamera().getPosition();
        var candidates=mc.level.getEntitiesOfClass(ShenronBossEntity.class,mc.player.getBoundingBox().inflate(100),
                b->b.isAlive()&&!b.isRemoved()&&b.isSilverAwakening()&&b.distanceToSqr(viewer)<=96*96);
        candidates.sort(Comparator.comparingDouble(b->b.distanceToSqr(viewer)));
        var distances=new HashMap<UUID,Double>();
        for(var b:candidates)distances.put(b.getUUID(),b.distanceToSqr(viewer));
        for(var p:SilverAwakeningReceipt.tails(mc.level))if(p.origin().distanceToSqr(viewer)<=96*96)
            distances.put(p.owner(),p.origin().distanceToSqr(viewer));
        VISUAL_BUDGET.clear();distances.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(3)
                .forEach(e->VISUAL_BUDGET.add(e.getKey()));
        var nearest=new HashSet<UUID>();
        for(var b:candidates){
            if(!VISUAL_BUDGET.contains(b.getUUID()))continue;
            nearest.add(b.getUUID());
            if(!DETAILS.containsKey(b.getUUID())){
                Vec3 from=b.position().add(0,.25,0);
                var hit=mc.level.clip(new ClipContext(from,from.add(0,-4.25,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,b));
                DETAILS.put(b.getUUID(),new Observed(b,b.getCinematicTicks(0),hit.getType()==HitResult.Type.MISS?null:hit.getLocation()));
            }
            float t=b.getCinematicTicks(0);
            // Optional GUI flash is occluded too; sample visibility on the client tick, never each render frame.
            DETAILS.get(b.getUUID()).sight=t>=160&&t<194&&b.distanceToSqr(mc.player)<=32*32&&mc.player.hasLineOfSight(b);
        }
        DETAILS.keySet().removeIf(id->!nearest.contains(id));
        SilverAwakeningReceipt.tails(mc.level); // Bounded expiry, including while the boss is culled.
    }
    public static void clear(){DETAILS.clear();VISUAL_BUDGET.clear();SilverAwakeningReceipt.clear();level=null;}
    public static void reloadListeners(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)manager->clear());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();}
    private static int quality(Minecraft mc,double distance){return SilverAwakeningRules.quality(2-mc.options.particles().get().getId(),distance);}

    public void begin(ShenronBossEntity boss,float partial,PoseStack stack,MultiBufferSource buffers){
        frame=null;var mc=Minecraft.getInstance();
        if(!boss.isSilverAwakening()||!DETAILS.containsKey(boss.getUUID())||mc.player==null)return;
        int q=quality(mc,boss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()));if(q<0)return;
        Frame captured=new Frame(boss,partial,stack,q);frame=captured;
        deferred.enqueue(stack,pose->draw(boss,captured,pose,buffers));
    }
    @Override public void renderForBone(PoseStack stack,ShenronBossEntity boss,GeoBone bone,RenderType type,
                                        MultiBufferSource buffers,VertexConsumer consumer,float partial,int light,int overlay){
        Frame f=frame;if(f==null||!f.owner.equals(boss.getUUID()))return;
        switch(bone.getName()){
            case "body"->{if(f.body==null){f.body=anchor(stack,bone,f,0,6,0);f.chest=anchor(stack,bone,f,0,7,-3.55F);}}
            case "right_hand"->{if(f.right==null)f.right=anchor(stack,bone,f,0,-.75F,-2.2F);}
            case "left_hand"->{if(f.left==null)f.left=anchor(stack,bone,f,0,-.75F,-2.2F);}
            default->{ }
        }
    }
    private static Vec3 anchor(PoseStack source,GeoBone bone,Frame f,float x,float y,float z){
        source.pushPose();
        try{
            RenderUtil.translateToPivotPoint(source,bone);
            Vector3f p=source.last().pose().transformPosition(x/16,y/16,z/16,new Vector3f());
            f.inverse.transformPosition(p);return new Vec3(p.x,p.y,p.z);
        }finally{source.popPose();}
    }
    private static void draw(ShenronBossEntity boss,Frame f,PoseStack stack,MultiBufferSource buffers){
        if(!boss.isSilverAwakening()||f.body==null||f.chest==null||f.right==null||f.left==null)return;
        double t=f.t,s=f.s;int segments=f.quality==2?64:f.quality==1?32:16;
        Vec3 front=Vec3.directionFromRotation(0,boss.yBodyRot),side=front.cross(new Vec3(0,1,0));
        double silhouette=Math.max(f.right.subtract(f.body).horizontalDistance(),f.left.subtract(f.body).horizontalDistance());
        double radius=Math.max(ringRadius(t)*s,silhouette+.12*s);
        var out=buffers.getBuffer(ShenronVfxGeometry.SILVER);
        double envelope=envelope(t,32,48,186,198),corona=.35*envelope(t,188,190,190,200);
        for(int i=0;i<2;i++){
            double a=(i==0?.58:.42)*envelope+(i==0?corona:0);
            if(a<=0)continue;
            stack.pushPose();try{
                stack.translate(f.body.x,f.body.y,f.body.z);stack.mulPose(Axis.YP.rotationDegrees(180-boss.yBodyRot));
                stack.mulPose(Axis.ZP.rotationDegrees(i==0?0:32));stack.mulPose(Axis.XP.rotationDegrees(i==0?18:-18));
                ring(out,stack,radius*(i==0?1:1.12),s*(i==0?.025:.018),segments,i==0?.035*t:-.042*t+Math.PI/2,
                        color(a,i==0?SILVER:BLUE));
            }finally{stack.popPose();}
        }
        if(f.quality>0){
            int ribbons=f.quality==2?2:1,n=f.quality==2?16:8;
            for(int i=0;i<ribbons;i++){
                double sign=i==0?1:-1,alpha=.5*envelope(t,40,48,176,188);if(alpha<=0)continue;
                Vec3 h=i==0?f.right:f.left;
                Vec3 control=h.add(side.scale(sign*.35*s)).add(front.scale(.2*s));
                Vec3 outside=f.chest.add(side.scale(sign*(radius+.2*s))).add(front.scale(.2*s))
                        .add(0,(.3+.06*Math.sin(.06*t+i*Math.PI))*s,0);
                Vec3 destination=f.body.add(side.scale(sign*radius)).add(front.scale(.3*radius));
                destination=destination.lerp(f.chest,smooth((t-80)/40));
                Vec3 last=h;
                for(int j=1;j<=n;j++){
                    double u=j/(double)n,v=1-u;
                    Vec3 p=h.scale(v*v*v).add(control.scale(3*v*v*u)).add(outside.scale(3*v*u*u)).add(destination.scale(u*u*u));
                    line(out,stack,last,p,s*(.022-.012*smooth((t-160)/16)),color(alpha,SILVER));last=p;
                }
            }
            for(int onset:BOLTS){
                double age=t-onset;if(age<0||age>=2)continue;
                int count=f.quality==2?3:1;
                for(int i=0;i<count;i++){
                    long seed=boss.getUUID().getLeastSignificantBits()^onset*31L^i*719L;
                    Vec3 end=f.chest.add(front.scale(.12*s)).add(side.scale((i-1)*.15*s));
                    Vec3 start=(i%2==0?f.right:f.left).add(front.scale(.12*s));
                    Vec3 delta=start.subtract(end);if(delta.length()>1.05*s)start=end.add(delta.normalize().scale(1.05*s));
                    shortBolt(out,stack,start,end,seed,.012*s,.06*s,color(.75*(1-age/2),WHITE));
                }
            }
        }
        Observed observed=DETAILS.get(boss.getUUID());
        if(f.quality>0&&observed!=null&&observed.ground!=null&&t<120){
            int birth=(int)t/8*8;double age=t-birth;
            if(birth>=8&&birth<112&&birth>=observed.since&&age<8){
                Vec3 ground=observed.ground.subtract(boss.position());
                for(int i=0;i<2;i++){
                    double angle=(boss.getUUID().hashCode()%512)*.1+birth*.23+i*Math.PI;
                    double r=s*(.55+.55*smooth((birth-8)/104D));
                    Vec3 mote=ground.add(Math.cos(angle)*(r+age*.008),age*.012,Math.sin(angle)*(r+age*.008));
                    line(out,stack,mote,mote.add(0,.04+.03*age/8,0),.02*s,color(.2*(1-age/8),SLATE));
                }
            }
        }
    }
    public static void flash(GuiGraphics graphics,float partial){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.screen!=null||mc.options.hideGui)return;
        double alpha=0;
        for(var observed:DETAILS.values())if(observed.sight&&observed.boss.distanceToSqr(mc.player)<=32*32
                && quality(mc,observed.boss.distanceToSqr(mc.player))==2)
            alpha=Math.max(alpha,SilverAwakeningRules.flash(observed.boss.getCinematicTicks(partial)));
        if(alpha>0)graphics.fill(0,0,graphics.guiWidth(),graphics.guiHeight(),color(alpha,WHITE));
    }
    @SubscribeEvent public static void tails(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        double now=mc.level.getGameTime()+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera=event.getCamera().getPosition();var buffers=mc.renderBuffers().bufferSource();boolean drew=false;
        for(var p:SilverAwakeningReceipt.tails(mc.level)){
            if(!VISUAL_BUDGET.contains(p.owner()))continue;
            double age=now-p.tick(),distance=p.origin().distanceToSqr(camera);int q=quality(mc,distance);
            if(q<0||age<0||age>=8||!event.getFrustum().isVisible(new AABB(p.origin(),p.origin()).inflate(10)))continue;
            var stack=event.getPoseStack();stack.pushPose();
            try{Vec3 v=p.origin().subtract(camera);stack.translate(v.x,v.y,v.z);
                ring(buffers.getBuffer(ShenronVfxGeometry.SILVER),stack,tailRadius(age),.07-.055*age/8,
                        q==2?64:q==1?32:16,0,color(tailAlpha(age),SILVER));drew=true;
            }finally{stack.popPose();}
        }
        if(drew)buffers.endBatch(ShenronVfxGeometry.SILVER);
    }
}
