package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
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
        Vec3 chest = world.add(f.chest);
        double core = coreRadius(t) * s;
        SkillMeshes.model(Asset.RELIC_ABYSS_CORE, f.owner, chest, b.getLookAngle(),
                core, core, core, coreAlpha(t), t, Priority.BODY);
        for (int i = 0; i < 3; i++) {
            double gain = ringGain(t, i);
            if (gain <= 0 || observed.quality == 0 && i > 0) continue;
            double size = radius(t) * s * RADII[i];
            var normal = new org.joml.Vector3f(0, 1, 0).rotateX((float)Math.toRadians(TILT_X[i]))
                    .rotateZ((float)Math.toRadians(TILT_Z[i])).rotateY((float)Math.toRadians(-f.yaw));
            SkillMeshes.surface(Asset.RELIC_ABYSS_BURST, new SkillMeshes.Key(f.owner, 0, i), world.add(f.body),
                    new Vec3(normal), size, size, gain * OUTER_ALPHA[i], spinTime(t), Priority.BODY);
        }
        if (observed.quality > 0) {
            double strength = t < 200 ? .35 * e(t,72,88,184,200) : .52 * e(t,200,216,324,344);
            for (int side : new int[]{-1, 1}) {
                var hand = world.add(side == 1 ? f.right : f.left);
                var key = new SkillMeshes.Key(f.owner, 1, side);
                SkillMeshes.beam(Asset.ABSORPTION_FLOW, key, hand, chest, .09 * s, strength, t, Priority.BODY);
                for (int beat : BOLTS) if (t >= beat && t < beat + 4)
                    SkillMeshes.beam(Asset.STORM_BOLT, key, hand, chest, .04 * s, .7 * (1 - (t - beat) / 4), t, Priority.DECORATION);
            }
        }
        for (int i = 0; i < PULSES.length; i++) {
            int onset = PULSES[i];
            if (!pulseAlive(t, onset) || observed.pulses[i] == null || observed.quality == 0 && onset != 360) continue;
            double age = t - onset, u = age / (onset == 360 ? 32 : onset == 384 ? 16 : 12);
            double reach = onset == 360 ? 10 : onset == 384 ? 6 : i == 0 ? 3 : i == 1 ? 4 : 5;
            double size = (onset >= 360 ? .5 : .35) * s + reach * s * out(u);
            SkillMeshes.ground(Asset.AWAKENING_SHOCK, new SkillMeshes.Key(f.owner, onset, 0),
                    observed.pulses[i], size, size, .65 * (1 - u) * (1 - u), age, Priority.CUE);
        }
    }
}
