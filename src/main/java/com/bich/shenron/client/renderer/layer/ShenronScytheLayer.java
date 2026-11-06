package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.combat.ShenronScythe;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** Geometry originates at the closed fist; it never floats beside the animated hand. */
public final class ShenronScytheLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final DeferredBoneRender deferred;
    public ShenronScytheLayer(GeoRenderer<ShenronBossEntity> renderer, DeferredBoneRender deferred){
        super(renderer);
        this.deferred = deferred;
    }
    @Override public void renderForBone(PoseStack stack,ShenronBossEntity boss,GeoBone bone,RenderType type,
            MultiBufferSource buffers,VertexConsumer ignored,float partial,int light,int overlay){
        double age=boss.scytheAge(partial);if(age<0||age>=ShenronScythe.END||!bone.getName().equals("giant_sword_grip"))return;
        float form=(float)ShenronScythe.formation(age),opacity=(float)ShenronScythe.opacity(age);if(form<=0)return;
        stack.pushPose();RenderUtil.translateToPivotPoint(stack,bone);stack.mulPose(Axis.XP.rotationDegrees(180));
        float scale=form/(1.2F*boss.getScale());stack.scale(scale,scale,scale);
        int violet=(Math.round(220*opacity)<<24)|0xA166FF,white=(Math.round(235*opacity)<<24)|0xD5C9FF;
        deferred.enqueue(stack, pose -> {
            VertexConsumer out=buffers.getBuffer(RenderType.dragonRays());
            // Crossed shaft faces and a crescent with a luminous cutting edge.
            quad(out,pose,-.12,-1, .12,-1, .12,25,-.12,25,violet);
            pose.pushPose();pose.mulPose(Axis.YP.rotationDegrees(90));
            quad(out,pose,-.12,-1,.12,-1,.12,25,-.12,25,white);pose.popPose();
            for(int i=0;i<ShenronScythe.BLADE.length;i++){
                var a=ShenronScythe.BLADE[i];var b=ShenronScythe.BLADE[(i+1)%ShenronScythe.BLADE.length];
                tri(out,pose,2.5,23,a[0],a[1],b[0],b[1],violet);
                double dx=b[0]-a[0],dy=b[1]-a[1],len=Math.hypot(dx,dy);
                quad(out,pose,a[0],a[1],b[0],b[1],b[0]-dy*.10/len,b[1]+dx*.10/len,a[0]-dy*.10/len,a[1]+dx*.10/len,white);
            }
        });
        stack.popPose();
    }
    private static void quad(VertexConsumer o,PoseStack s,double ax,double ay,double bx,double by,double cx,double cy,double dx,double dy,int c){tri(o,s,ax,ay,bx,by,cx,cy,c);tri(o,s,ax,ay,cx,cy,dx,dy,c);}
    private static void tri(VertexConsumer o,PoseStack s,double ax,double ay,double bx,double by,double cx,double cy,int c){
        o.addVertex(s.last(),(float)ax,(float)ay,0).setColor(c);o.addVertex(s.last(),(float)bx,(float)by,0).setColor(c);o.addVertex(s.last(),(float)cx,(float)cy,0).setColor(c);
        o.addVertex(s.last(),(float)cx,(float)cy,0).setColor(c);o.addVertex(s.last(),(float)bx,(float)by,0).setColor(c);o.addVertex(s.last(),(float)ax,(float)ay,0).setColor(c);
    }
}
