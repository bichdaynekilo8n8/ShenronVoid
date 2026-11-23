package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Render-only eclipse. Never writes the client or server world clock, even temporarily. */
@EventBusSubscriber(modid=ShenronMod.MODID,value=Dist.CLIENT)
public final class ShenronPhase5SkyEvents {
    private ShenronPhase5SkyEvents() { }
    private static boolean ordinaryFog(Minecraft mc){
        if(mc.gameRenderer.getMainCamera().getFluidInCamera()!=FogType.NONE)return false;
        return !(mc.gameRenderer.getMainCamera().getEntity() instanceof net.minecraft.world.entity.LivingEntity living)
                ||!living.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)&&!living.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS);
    }
    @SubscribeEvent public static void sky(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY)return;
        var mc=Minecraft.getInstance();var boss=ShenronAwakeningClientEvents.getRitualBoss();
        var dying=deathBoss(mc);
        if((boss==null&&dying==null)||mc.level==null||!mc.level.dimensionType().hasSkyLight()||!ordinaryFog(mc))return;
        if(dying!=null){deathSky(event,dying);return;}
        float t=boss.getCinematicTicks(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        double amount=.45*ShenronPhase5Rules.between(t,214,250)*(1-ShenronPhase5Rules.between(t,380,400))
                *ShenronAwakeningClientEvents.environmentWeight(boss);
        if(amount<=0)return;
        // Camera-centered upper dome, before terrain: roof/walls occlude it normally. Color only, no depth writes.
        var stack=event.getPoseStack();var buffers=mc.renderBuffers().bufferSource();var out=buffers.getBuffer(SILVER);
        int tint=color(amount,0x190B30),sectors=16,bands=4;
        for(int band=0;band<bands;band++)for(int i=0;i<sectors;i++){
            Vec3 a=dome(i,band,sectors,bands),b=dome(i+1,band,sectors,bands),c=dome(i,band+1,sectors,bands),d=dome(i+1,band+1,sectors,bands);
            tri(out,stack,a,b,c,tint);tri(out,stack,b,d,c,tint);
        }
        buffers.endBatch(SILVER);
    }
    private static com.bich.shenron.entity.ShenronBossEntity deathBoss(Minecraft mc){
        if(mc.level==null||mc.player==null||!mc.level.dimension().equals(com.bich.shenron.world.UnknownRealm.KEY))return null;
        return mc.level.getEntitiesOfClass(com.bich.shenron.entity.ShenronBossEntity.class,
                mc.player.getBoundingBox().inflate(96),com.bich.shenron.client.renderer.ShenronSovereignDeathRenderer::active)
                .stream().min(java.util.Comparator.comparingDouble(b->b.distanceToSqr(mc.player))).orElse(null);
    }
    private static double deathWeight(com.bich.shenron.entity.ShenronBossEntity boss,float partial){
        float t=com.bich.shenron.client.animation.ShenronSovereignDeathPose.time(boss,partial);
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return ShenronPhase5Rules.between(t,50,180)*(1-ShenronPhase5Rules.between(t,400,590))
                *Math.clamp(1-Math.sqrt(boss.distanceToSqr(camera))/96,0,1);
    }
    private static void deathSky(RenderLevelStageEvent event,com.bich.shenron.entity.ShenronBossEntity boss){
        double amount=.18*deathWeight(boss,event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if(amount<=0)return;
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();var out=buffers.getBuffer(SILVER);
        for(int band=0;band<3;band++)for(int i=0;i<16;i++){
            Vec3 a=dome(i,band,16,3),b=dome(i+1,band,16,3),c=dome(i,band+1,16,3),d=dome(i+1,band+1,16,3);
            int tint=color(amount,band==0?0xE9E5FF:0x806499);
            tri(out,event.getPoseStack(),a,b,c,tint);tri(out,event.getPoseStack(),b,d,c,tint);
        }
        buffers.endBatch(SILVER);
    }
    private static Vec3 dome(int sector,int band,int sectors,int bands){
        double azimuth=sector*2*Math.PI/sectors,polar=band*Math.PI/(2*bands);
        return new Vec3(96*Math.cos(azimuth)*Math.sin(polar),96*Math.cos(polar),96*Math.sin(azimuth)*Math.sin(polar));
    }
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor event){
        var mc=Minecraft.getInstance();if(!ordinaryFog(mc))return;
        var dying=deathBoss(mc);
        if(dying!=null){
            float weight=(float)deathWeight(dying,(float)event.getPartialTick())*.22F;
            event.setRed(net.minecraft.util.Mth.lerp(weight,event.getRed(),.48F));
            event.setGreen(net.minecraft.util.Mth.lerp(weight,event.getGreen(),.36F));
            event.setBlue(net.minecraft.util.Mth.lerp(weight,event.getBlue(),.64F));return;
        }
        var boss=ShenronAwakeningClientEvents.getRitualBoss();if(boss==null)return;
        float t=boss.getCinematicTicks((float)event.getPartialTick());
        float amount=(float)(.42F*ShenronPhase5Rules.between(t,214,260)*(1-ShenronPhase5Rules.between(t,380,400))
                *ShenronAwakeningClientEvents.environmentWeight(boss));
        event.setRed(net.minecraft.util.Mth.lerp(amount,event.getRed(),.09F));
        event.setGreen(net.minecraft.util.Mth.lerp(amount,event.getGreen(),.035F));
        event.setBlue(net.minecraft.util.Mth.lerp(amount,event.getBlue(),.17F));
    }
}
