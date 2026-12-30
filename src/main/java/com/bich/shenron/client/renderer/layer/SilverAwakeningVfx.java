package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.combat.SilverAwakeningReceipt;
import com.bich.shenron.combat.SilverAwakeningRules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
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
import static com.bich.shenron.combat.SilverAwakeningRules.*;

/** One bounded Silver track. Anchors come from the animated bone walk, not guessed body heights. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class SilverAwakeningVfx extends GeoRenderLayer<ShenronBossEntity> {
    private static final class Observed {
        final ShenronBossEntity boss;final float since;final Vec3 ground;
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
        if (!CinematicRenderPipeline.mainView()) return;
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
        var world = SkillMeshes.socket(stack, 0, 0, 0);
        var chest = world.add(f.chest);
        double gain = envelope(t,32,48,186,198);
        double corona = .35 * envelope(t,188,190,190,200);
        SkillMeshes.surface(Asset.SILVER_MARK, f.owner, world.add(f.body), front, radius, radius,
                .58 * gain + corona, t, Priority.BODY);
        SkillMeshes.model(Asset.RELIC_SILVER_CORE, f.owner, chest, front,
                .24 * s, .24 * s, .24 * s, gain + corona, t, Priority.BODY);
        if (f.quality == 0) return;
        for (int sign : new int[]{-1, 1}) {
            var hand = world.add(sign == 1 ? f.right : f.left);
            var key = new SkillMeshes.Key(f.owner, 2, sign);
            var end = world.add(f.body).add(side.scale(sign * radius)).add(front.scale(.3 * radius))
                    .lerp(chest, smooth((t - 80) / 40));
            SkillMeshes.beam(Asset.ABSORPTION_FLOW, key, hand, end, .095 * s,
                    .5 * envelope(t,40,48,176,188), t, Priority.BODY);
            for (int onset : BOLTS) if (t >= onset && t < onset + 2)
                SkillMeshes.beam(Asset.STORM_BOLT, key, hand, chest, .04 * s,
                        .75 * (1 - (t - onset) / 2), t, Priority.DECORATION);
        }
        Observed observed = DETAILS.get(f.owner);
        if (observed != null && observed.ground != null && t >= observed.since && t < 120)
            SkillMeshes.ground(Asset.SUMMON_MOTES, f.owner, observed.ground, 1.1 * s, 1.1 * s,
                    .24 * envelope(t,8,24,104,120), t, Priority.DECORATION);
    }
    @SubscribeEvent public static void tails(RenderLevelStageEvent event){
        if(!SkillMeshes.frame(event))return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        double now=mc.level.getGameTime()+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera=event.getCamera().getPosition();
        for(var p:SilverAwakeningReceipt.tails(mc.level)){
            if(!VISUAL_BUDGET.contains(p.owner()))continue;
            double age=now-p.tick(),distance=p.origin().distanceToSqr(camera);int q=quality(mc,distance);
            if(q<0||age<0||age>=8||!event.getFrustum().isVisible(new AABB(p.origin(),p.origin()).inflate(10)))continue;
            SkillMeshes.ground(Asset.AWAKENING_SHOCK, p, p.origin(), tailRadius(age), tailRadius(age),
                    tailAlpha(age), age, Priority.CUE);
        }
    }
}
