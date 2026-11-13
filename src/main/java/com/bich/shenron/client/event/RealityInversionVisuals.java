package com.bich.shenron.client.event;

import com.bich.shenron.combat.RealityInversion;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.util.Comparator;

/** Counter-rotating 3D lattice with the actual 36x36 boundary; no world/shader mutation. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class RealityInversionVisuals {
    private RealityInversionVisuals(){ }
    @SubscribeEvent public static void world(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        var fields=RealityInversion.fields(mc.level);if(fields.isEmpty())return;
        var buffers=mc.renderBuffers().bufferSource();VertexConsumer out=buffers.getBuffer(RenderType.dragonRays());
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);double now=mc.level.getGameTime()+partial;
        Vec3 camera=e.getCamera().getPosition();PoseStack stack=e.getPoseStack();
        // Multiplayer: cap the expensive inner lattice to three nearest fields.
        // Authoritative server inversion and the 36-block boundary are untouched.
        for(var f:fields.stream().filter(field -> now >= field.start() && now < field.end())
                .filter(field -> field.center().distanceToSqr(camera) <= 160D * 160D)
                .sorted(Comparator.comparingDouble(
                        field -> field.center().distanceToSqr(camera))).limit(3).toList()){
            int detail=ShenronVisualBudget.segments(f.center().distanceToSqr(camera));
            if(now>=f.end()||detail==0)continue;
            float fade=ShenronVisualBudget.envelope(now-f.start(),f.end()-f.start(),8,8);
            if(fade<=0)continue;
            Vec3 center=f.center();var owner=mc.level.getEntity(f.entityId());if(owner!=null)center=owner.getPosition(partial);
            stack.pushPose();stack.translate(center.x-camera.x,center.y-camera.y,center.z-camera.z);
            int color=((int)(155*fade)<<24)|0xBCA3FF;
            for(int y=-18;y<=18;y+=36)for(int i=0;i<4;i++){
                double a=i*Math.PI/2+Math.PI/4,b=(i+1)*Math.PI/2+Math.PI/4;
                line(out,stack,new Vec3(Math.cos(a)*18*Math.sqrt(2),y,Math.sin(a)*18*Math.sqrt(2)),
                    new Vec3(Math.cos(b)*18*Math.sqrt(2),y,Math.sin(b)*18*Math.sqrt(2)),.055,color);
                if(y==-18)line(out,stack,new Vec3(Math.cos(a)*18*Math.sqrt(2),-18,Math.sin(a)*18*Math.sqrt(2)),
                    new Vec3(Math.cos(a)*18*Math.sqrt(2),18,Math.sin(a)*18*Math.sqrt(2)),.055,color);
            }
            int segments=detail>=64?48:detail>=32?24:12;
            for(int plane=0;plane<3;plane++)for(int i=0;i<segments;i++){
                double a=i*Math.PI*2/segments+now*(plane==1?-.045:.035),b=a+Math.PI*2/segments;
                Vec3 p=orbit(a,plane),q=orbit(b,plane);line(out,stack,p,q,.035,color);
            }
            stack.popPose();
        }
    }
    private static Vec3 orbit(double a,int plane){double x=Math.cos(a)*8,y=Math.sin(a)*8;return plane==0?new Vec3(x,y,0):plane==1?new Vec3(0,x,y):new Vec3(y,0,x);}
    private static void line(VertexConsumer out,PoseStack s,Vec3 a,Vec3 b,double w,int color){
        Vec3 side=b.subtract(a).cross(new Vec3(.4,.8,.3)).normalize().scale(w);
        tri(out,s,a.subtract(side),a.add(side),b.add(side),color);tri(out,s,a.subtract(side),b.add(side),b.subtract(side),color);
        tri(out,s,b.add(side),a.add(side),a.subtract(side),color);tri(out,s,b.subtract(side),b.add(side),a.subtract(side),color);
    }
    private static void tri(VertexConsumer out,PoseStack s,Vec3 a,Vec3 b,Vec3 c,int color){
        out.addVertex(s.last(),(float)a.x,(float)a.y,(float)a.z).setColor(color);
        out.addVertex(s.last(),(float)b.x,(float)b.y,(float)b.z).setColor(color);
        out.addVertex(s.last(),(float)c.x,(float)c.y,(float)c.z).setColor(color);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||!RealityInversion.affected(mc.player))return;
        var gui=e.getGuiGraphics();
        gui.fill(0,0,gui.guiWidth(),gui.guiHeight(),0x0C6736A3);
        gui.drawCenteredString(mc.font,Component.translatable("reality_inversion.shenronvoid.active"),gui.guiWidth()/2,gui.guiHeight()-72,0xFFE5CEFF);
    }
}
