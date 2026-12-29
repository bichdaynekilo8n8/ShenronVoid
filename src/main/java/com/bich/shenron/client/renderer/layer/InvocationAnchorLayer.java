package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.LindverInvocationRenderer;
import com.bich.shenron.entity.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Capture only. The encounter is drawn once in world space after both real actors' mesh passes. */
public final class InvocationAnchorLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    private final DeferredBoneRender deferred;
    private T actor;private Matrix4f inverse;private Vec3 origin,hand,chest,normal;
    public InvocationAnchorLayer(GeoRenderer<T> renderer,DeferredBoneRender deferred){super(renderer);this.deferred=deferred;}
    public void begin(T entity,float partial,PoseStack stack){
        actor=null;hand=null;chest=null;normal=null;
        if (!com.bich.shenron.client.renderer.CinematicRenderPipeline.mainView()) return;
        if(!(entity instanceof ShenronBossEntity s&&s.isPhaseFourSummoning())
                &&!(entity instanceof LindverEntity l&&l.isLinkedMaterializing()))return;
        this.actor=entity;inverse=new Matrix4f(stack.last().pose()).invert();origin=entity.getPosition(partial);
        deferred.enqueue(stack,ignored->{if(actor==entity)LindverInvocationRenderer.anchors(entity,hand,chest,normal);});
    }
    @Override public void renderForBone(PoseStack stack,T entity,GeoBone bone,RenderType type,
            MultiBufferSource buffers,VertexConsumer consumer,float partial,int light,int overlay){
        if(actor!=entity)return;
        if(entity instanceof ShenronBossEntity){
            if(bone.getName().equals("right_hand")&&hand==null){
                hand=point(stack,bone,0,-.75F,-2.25F);
                Vector3f v=stack.last().pose().transformDirection(0,0,-1,new Vector3f());inverse.transformDirection(v);v.normalize();normal=new Vec3(v.x,v.y,v.z);
            }
            if(bone.getName().equals("chest")&&chest==null)chest=point(stack,bone,0,2,-3.5F);
        }else if(bone.getName().equals("UpperBody")&&chest==null)chest=point(stack,bone,0,0,-2.3F);
    }
    private Vec3 point(PoseStack stack,GeoBone bone,float x,float y,float z){
        stack.pushPose();try{
            RenderUtil.translateToPivotPoint(stack,bone);
            Vector3f p=stack.last().pose().transformPosition(x/16,y/16,z/16,new Vector3f());inverse.transformPosition(p);
            return origin.add(p.x,p.y,p.z);
        }finally{stack.popPose();}
    }
}
