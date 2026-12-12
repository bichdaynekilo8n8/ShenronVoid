package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.client.renderer.SkyfractureSceneRenderer;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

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
        if(!CinematicRenderPipeline.sky(event))return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||(!mc.level.dimensionType().hasSkyLight()&&!mc.level.dimension().equals(UnknownRealm.KEY))
                ||!ordinaryFog(mc))return;
        var boss=ShenronAwakeningClientEvents.getRitualBoss();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double dying=deathWeight(mc,partial);
        if(boss==null&&dying<=0)return;
        if(mc.level.dimension().equals(UnknownRealm.KEY)&&mc.level.effects() instanceof UnknownRealmEffects effects){
            float tint=(float)(dying>0?.72*dying:eclipseWeight(boss,partial));
            if(tint>0)effects.renderVeil(event.getModelViewMatrix(),tint);
            return;
        }
        if(boss==null)return;
        double amount=eclipseWeight(boss,event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if(amount<=0)return;
        SkyfractureSceneRenderer.veil(event, amount, 0x756981);
    }
    private static double eclipseWeight(com.bich.shenron.entity.ShenronBossEntity boss,float partial){
        float t=boss.getCinematicTicks(partial);
        return .45*ShenronPhase5Rules.between(t,214,250)*(1-ShenronPhase5Rules.between(t,380,400))
                *ShenronAwakeningClientEvents.environmentWeight(boss);
    }
    private static double deathWeight(Minecraft mc,float partial){
        var active = ShenronMusicPacket.lastCovenant(mc.level);
        if (active == null) return 0;
        var scene = active.packet().deathScene();
        var center = scene.layout() == 0 ? scene.origin() : AltarEncounter.anchor();
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        double radius = com.bich.shenron.client.renderer.ShenronSovereignDeathRenderer.radius(scene.layout());
        double distance = Math.hypot(camera.x - center.x, camera.z - center.z);
        return ShenronDeathCinematic.storm(active.ticks(mc.level.getGameTime()) + partial)
                * Math.clamp(1 - (distance - radius) / 36, 0, 1);
    }
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor event){
        var mc=Minecraft.getInstance();if(mc.level==null || !ordinaryFog(mc))return;
        double dying=deathWeight(mc,(float)event.getPartialTick());
        if(dying>0){
            float weight=(float)dying*.46F;
            event.setRed(net.minecraft.util.Mth.lerp(weight,event.getRed(),.11F));
            event.setGreen(net.minecraft.util.Mth.lerp(weight,event.getGreen(),.075F));
            event.setBlue(net.minecraft.util.Mth.lerp(weight,event.getBlue(),.21F));return;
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
