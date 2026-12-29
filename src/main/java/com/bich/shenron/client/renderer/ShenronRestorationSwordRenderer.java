package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.ShenronRestorationSwordEntity;
import com.bich.shenron.combat.ShenronRestorationRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** One depth-tested silver mesh pass per sword. Time, HP and remaining count come from the server. */
public final class ShenronRestorationSwordRenderer extends EntityRenderer<ShenronRestorationSwordEntity> {
    private static final Vec3 HILT = new Vec3(0, ShenronRestorationSwordEntity.HEIGHT, 0);
    private static final int[] SIDES = {-1, 1};
    public ShenronRestorationSwordRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public ResourceLocation getTextureLocation(ShenronRestorationSwordEntity sword) { return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS; }

    @Override public boolean shouldRender(ShenronRestorationSwordEntity sword, Frustum view,
                                          double x, double y, double z) {
        var owner = sword.ownerBoss();
        return owner != null && owner.isRestoring() && sword.distanceToSqr(x,y,z) <= 160*160
                && view.isVisible(sword.getBoundingBox().minmax(owner.getBoundingBox()).inflate(1.8));
    }

    @Override public void render(ShenronRestorationSwordEntity sword, float yaw, float partial,
                                 PoseStack pose, MultiBufferSource buffers, int light) {
        var boss = sword.ownerBoss();
        if (boss == null || !boss.isRestoring() || ShaderPackState.shadowPass()) return;
        double d = entityRenderDispatcher.distanceToSqr(sword);
        int budget = ShenronVisualBudget.segments(d);
        if (budget == 0) return;
        double t = Math.clamp(ShenronRestorationRules.DURATION - boss.restorationRemaining() + partial,
                0, ShenronRestorationRules.DURATION);
        double power = Math.clamp(t / ShenronRestorationRules.DURATION, 0, 1);
        double flare = power * power * power;
        int violet = color(.48 + .45 * flare, 0xb880ff);
        int silver = color(.78 + .22 * flare, 0xe5f1ff);
        Vec3 end = boss.getPosition(partial).add(0, boss.getBbHeight() * .52, 0).subtract(sword.getPosition(partial));
        VertexConsumer out = buffers.getBuffer(SILVER);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation((float)Math.atan2(end.x, end.z)));
        // Four bevels, a recessed violet fuller, swept quillons and a cut crystal pommel.
        Vec3 tip = new Vec3(0,-.13,0), shoulder = new Vec3(0,4.95,0);
        for (int sign : SIDES) {
            Vec3 edge = new Vec3(sign*.47,4.82,0);
            Vec3 guard = new Vec3(sign*.83,5.23,0);
            for (int face : SIDES) {
                Vec3 spine = new Vec3(0,4.9,face*.21);
                tri(out,pose,tip,edge,spine,face*sign > 0 ? silver : 0xeeaa9fe4);
                tri(out,pose,tip,spine,new Vec3(sign*.16,4.82,face*.16),0xea8441d6);
                tri(out,pose,edge,guard,spine,0xffcfb1ff);
                tri(out,pose,spine,shoulder,guard,silver);
                tri(out,pose,edge,guard,new Vec3(sign*.73,4.60,face*.08),violet);
                tri(out,pose,tip,edge,new Vec3(sign*(.61 + .12*flare),4.80,face*.04),
                        color(.12 + .3*flare,0xd496ff));
            }
            line(out,pose,tip,edge,.027 + .025*flare,0xfff9ffff);
            line(out,pose,shoulder,guard,.056,silver);
        }
        crystal(out,pose,4.94,.32,.34,0xffdfbfff);
        crystal(out,pose,5.65,.65,.135,0xff7450bd);
        crystal(out,pose,6.28,.32,.24,0xfff4ebff);
        for (int i=0; i<4; i++) {
            pose.pushPose();
            pose.translate(0,5.35 + i*.19,0);
            ring(out,pose,.14,.025,10,t*.03,silver);
            pose.popPose();
        }
        pose.popPose();

        pose.pushPose();
        pose.translate(0,.042,0);
        ring(out,pose,1.62,.042,budget,t*.03,violet);
        ring(out,pose,1.48,.015,budget,-t*.025,silver);
        ring(out,pose,.82,.045,budget/2,t*.05,violet);
        for (int i=0; i<8; i++) {
            double angle = t*.018 + i*Math.PI/4;
            Vec3 at = radial(angle,1.39);
            line(out,pose,at,radial(angle + Math.PI/2,1.39),.017,violet);
            tri(out,pose,at,radial(angle-.06,1.65),radial(angle+.06,1.65),silver);
        }
        pose.popPose();

        // Both ends fixed. Independent moving highlights travel from pommel to chest.
        double width = .032 + .038*flare;
        beam(out,pose,HILT,end,width*3,color(.24+.3*flare,0x994dff));
        beam(out,pose,HILT,end,width,silver);
        for (int i=0; i<(budget >= 32 ? 4 : 2); i++) {
            double f = (t*.027 + i*.25) % 1;
            beam(out,pose,HILT.lerp(end,f),HILT.lerp(end,Math.min(1,f+.058)),width*1.85,0xffffffff);
        }
        if (d < 72*72) healthBar(sword,pose,out,buffers);
    }

    private void healthBar(ShenronRestorationSwordEntity sword, PoseStack pose,
                           VertexConsumer out, MultiBufferSource buffers) {
        pose.pushPose();
        pose.translate(0,7.06,0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(.035F,-.035F,.035F);
        float ratio = Math.clamp(sword.getHealth()/Math.max(1,sword.getMaxHealth()),0F,1F);
        rect(out,pose,-34,34,-3,4,0,0xe51b102e);
        rect(out,pose,-33,-33+66*ratio,-2,3,.08,0xffab76ff);
        rect(out,pose,-33,-33+66*ratio,-2,-1,.12,0xfff5eaff);
        String caption = (int)Math.ceil(sword.getHealth()) + " / " + (int)Math.ceil(sword.getMaxHealth());
        getFont().drawInBatch(caption,-getFont().width(caption)/2F,-14,0xfffaf5ff,true,
                pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void rect(VertexConsumer out, PoseStack pose, double x1,double x2,double y1,double y2,double z,int tint) {
        Vec3 a=new Vec3(x1,y1,z),b=new Vec3(x1,y2,z),c=new Vec3(x2,y2,z),d=new Vec3(x2,y1,z);
        tri(out,pose,a,b,c,tint);
        tri(out,pose,a,c,d,tint);
    }

    private static Vec3 radial(double angle,double r) { return new Vec3(r*Math.cos(angle),0,r*Math.sin(angle)); }

    private static void crystal(VertexConsumer out,PoseStack pose,double y,double h,double r,int tint) {
        Vec3 top=new Vec3(0,y+h,0),base=new Vec3(0,y-h,0);
        for(int i=0;i<6;i++){
            Vec3 a=radial(i*Math.PI/3,r).add(0,y,0),b=radial((i+1)*Math.PI/3,r).add(0,y,0);
            tri(out,pose,top,a,b,tint);
            tri(out,pose,base,b,a,i%2==0 ? 0xff9f68f4 : tint);
        }
    }

    private static void beam(VertexConsumer out,PoseStack pose,Vec3 a,Vec3 b,double width,int tint) {
        line(out,pose,a,b,width,tint);
        Vec3 axis=b.subtract(a).normalize();
        Vec3 up=axis.cross(new Vec3(0,1,0)).cross(axis).normalize().scale(width);
        tri(out,pose,a.add(up),b.add(up),b.subtract(up),tint);
        tri(out,pose,a.add(up),b.subtract(up),a.subtract(up),tint);
    }
}
