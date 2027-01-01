package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.ShenronMod;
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
        double dying = deathWeight(mc, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (dying > 0 && mc.level.dimension().equals(UnknownRealm.KEY)
                && mc.level.effects() instanceof UnknownRealmEffects effects)
            effects.renderVeil(event.getModelViewMatrix(), (float)(.72 * dying));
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
    }
}
