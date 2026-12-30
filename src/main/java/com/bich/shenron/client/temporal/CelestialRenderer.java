package com.bich.shenron.client.temporal;

import com.bich.shenron.combat.CelestialAnnihilation;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.util.*;
import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.combat.CelestialRules.*;

/** Skill 33 only. Cached spherical topology, original 512px assets, vanilla materials.
 * All scene ages use the server's world tick, including late join and dimension changes.
 */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class CelestialRenderer {
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if (!SkillMeshes.frame(e)) return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        double now=mc.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = e.getCamera().getPosition();
        var scenes=new ArrayList<>(CelestialAnnihilation.scenes(mc.level));
        if(scenes.isEmpty())return;
        scenes.sort(Comparator.comparingDouble(s->camera.distanceToSqr(Vec3.atCenterOf(s.center()))));
        int drawn=0;
        for(var scene:scenes){
            double age=now-scene.start();if(age<0||age>=END)continue;
            Vec3 center=Vec3.atCenterOf(scene.center());
            var bounds = new AABB(center.x-240,center.y-260,center.z-240,center.x+240,center.y+560,center.z+240);
            if (!bounds.contains(camera) && !e.getFrustum().isVisible(bounds)) continue;
            if (Math.hypot(camera.x - center.x, camera.z - center.z) > 900) continue;
            if(drawn++>=3)break;
            var portal = center.add(0, PORTAL_HEIGHT, 0);
            double open = portalEnvelope(age);
            SkillMeshes.surface(Asset.CELESTIAL_GATE, new Key(scene.center(), scene.start(), 0), portal,
                    SkillMeshes.UP, 145 * open, 145 * open, open, age, Priority.CUE);
            if (age < PORTAL_END) {
                double charge = smooth(progress(age, 0, CHARGE_END));
                SkillMeshes.beam(Asset.BEAM_CORE, new Key(scene.center(), scene.start(), 1), center, portal,
                        .5 + 3 * charge, charge * (1 - open), age, Priority.CUE);
            }
            if (age >= PORTAL_END && age < IMPACT + 8) {
                var planet = center.add(0, planetHeight(age), 0);
                var rotation = new Vec3(Math.sin(age * .0023), 0, Math.cos(age * .0023));
                double fade = 1 - smooth(progress(age, IMPACT, IMPACT + 8));
                SkillMeshes.model(Asset.CELESTIAL_PLANET, new Key(scene.center(), scene.start(), 2),
                        planet, rotation, PLANET_RADIUS, PLANET_RADIUS, PLANET_RADIUS, fade, age, Priority.CUE);
                double shell = PLANET_RADIUS * 1.08;
                SkillMeshes.model(Asset.CELESTIAL_ATMOSPHERE, new Key(scene.center(), scene.start(), 3),
                        planet, rotation, shell, shell, shell, fade * .41, age, Priority.BODY);
            }
            if (age >= EMERGENCE_END && age < IMPACT) {
                double approach = progress(age, EMERGENCE_END, IMPACT);
                double reach = 106 + approach * 34;
                SkillMeshes.ground(Asset.BLACK_COLLAPSE, new Key(scene.center(), scene.start(), 4),
                        center, reach, reach, .08 + .25 * approach, age, Priority.CUE);
            }
            if (age >= IMPACT) {
                double radius = RADIUS * smooth(progress(age, IMPACT, WAVE_END));
                SkillMeshes.ground(Asset.CELESTIAL_SHOCK, new Key(scene.center(), scene.start(), 5),
                        center, radius, radius, 1 - smooth(progress(age - IMPACT, 90, 160)), age, Priority.CUE);
                SkillMeshes.beam(Asset.BEAM_PLASMA, new Key(scene.center(), scene.start(), 6), center,
                        center.add(0, 520, 0), 7 + 12 * progress(age - IMPACT, 0, 25),
                        .55 * Math.exp(-(age - IMPACT) / 26), age, Priority.BODY);
            }
        }
    }

    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles e){
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        double now=mc.level.getGameTime()+e.getPartialTick();
        for(var s:CelestialAnnihilation.scenes(mc.level)){
            double t=now-s.start()-IMPACT,d=mc.player.position().distanceTo(Vec3.atCenterOf(s.center()));
            if(t<0||t>120||d>512)continue;
            double amount=1.5*Math.exp(-t/28)*(1-d/512);
            e.setPitch(e.getPitch()+(float)(Math.sin(now*1.7)*amount));e.setYaw(e.getYaw()+(float)(Math.sin(now*1.3)*amount*.6));
        }
    }
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor e){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        for(var s:CelestialAnnihilation.scenes(mc.level)){
            double age=mc.level.getGameTime()+e.getPartialTick()-s.start();
            double distance=mc.player.position().distanceTo(Vec3.atCenterOf(s.center()));
            if(age<0||age>=END||distance>640)continue;
            double fade=1-smooth(progress(age,WAVE_END,END));
            float dark=(float)(.32*smooth(progress(age,CHARGE_END,APPROACH))*fade*(1-distance/640));
            double maximumFlash = com.bich.shenron.world.altar.CovenantClientConfig.REALITY_REDUCED_FLASH.get()
                    || com.bich.shenron.client.renderer.CinematicMaterials.reduced() ? .13 : .58;
            float flash = (float) ((age >= IMPACT && age < IMPACT + 5
                    ? (1 - (age - IMPACT) / 5) * maximumFlash : 0) * (1 - distance / 640));
            e.setRed((e.getRed()*(1-dark)+.07F*dark)*(1-flash)+flash);
            e.setGreen((e.getGreen()*(1-dark)+.035F*dark)*(1-flash)+flash*.94F);
            e.setBlue((e.getBlue()*(1-dark)+.16F*dark)*(1-flash)+flash);
        }
    }
}
