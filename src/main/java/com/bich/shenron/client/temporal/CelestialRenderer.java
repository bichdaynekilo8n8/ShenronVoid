package com.bich.shenron.client.temporal;

import com.bich.shenron.client.renderer.PhotonSkillVfx;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Asset.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Priority.*;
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
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.combat.CelestialRules.*;

/** Skill 33 only. Cached spherical topology, original 512px assets, vanilla materials.
 * All scene ages use the server's world tick, including late join and dimension changes.
 */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class CelestialRenderer {
    private CelestialRenderer() {}

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!PhotonSkillVfx.frame(event)) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        for (var scene : CelestialAnnihilation.scenes(level)) {
            double age = now - scene.start();
            if (age < 0 || age >= END) continue;
            Vec3 contact = Vec3.atCenterOf(scene.center()).add(0, .06, 0);
            if (Math.hypot(contact.x - camera.x, contact.z - camera.z) > 900) continue;
            var key = new PhotonSkillVfx.Key(scene.center(), scene.start(), 0);
            double open = portalEnvelope(age);
            if (open > 0) distant(CELESTIAL_GATE, key, contact.add(0, PORTAL_HEIGHT, 0), camera,
                    130 * open, 98 * open, 6, open, age);
            if (age < PORTAL_END) {
                double charge = progress(age, 0, PORTAL_END);
                model(ANNIHILATION_INTAKE, key, contact.add(0, 2.8 + 16 * charge, 0), FORWARD,
                        3 + 15 * charge, 3 + 13 * charge, 3 + 15 * charge, .54 * charge, age, BODY);
            }
            if (age >= PORTAL_END && age < IMPACT + 8) {
                Vec3 actual = contact.add(0, planetHeight(age), 0);
                double radius = PLANET_RADIUS * (.20 + .80 * smooth(progress(age, PORTAL_END, EMERGENCE_END)));
                double fade = 1 - smooth(progress(age, IMPACT, IMPACT + 8));
                distant(CELESTIAL_PLANET, key, actual, camera, radius, radius, radius, fade, age);
                distant(CELESTIAL_ATMOSPHERE, key, actual, camera, radius * 1.06, radius * 1.06,
                        radius * 1.06, fade * .47, age);
            }
            if (age >= IMPACT - 44 && age < IMPACT + 12) {
                double warning = age < IMPACT ? .17 + .42 * progress(age, IMPACT - 44, IMPACT)
                        : 1 - progress(age, IMPACT, IMPACT + 12);
                ground(CELESTIAL_SHOCK, new PhotonSkillVfx.Key(key, 0, 1), contact.add(0, .065, 0),
                        RADIUS, RADIUS, warning, age, CUE);
            }
            if (age >= IMPACT) {
                double t = progress(age, IMPACT, WAVE_END);
                double fade = 1 - progress(age, WAVE_END, END);
                double radius = Math.max(1, RADIUS * t);
                ground(CELESTIAL_SHOCK, key, contact, radius, radius, fade * (1 - .57 * t), age - IMPACT, CUE);
                ground(METEOR_CRATER, key, contact.add(0, .02, 0), 66, 66, fade * .47, age - IMPACT, BODY);
            }
        }
    }

    private static void distant(PhotonSkillVfx.Asset asset, Object key, Vec3 actual, Vec3 camera,
                                double x, double y, double z, double opacity, double age) {
        Vec3 offset = actual.subtract(camera);
        double factor = Math.min(1, 148 / Math.max(1, offset.length()));
        Vec3 axis = asset == CELESTIAL_GATE ? new Vec3(0, 1, 0)
                : Vec3.directionFromRotation(2, (float) (age * .17));
        model(asset, key, camera.add(offset.scale(factor)), axis, x * factor, y * factor, z * factor, opacity, age, CUE);
    }

    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles e){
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
            float flash=(float)((age>=IMPACT&&age<IMPACT+5?(1-(age-IMPACT)/5)*.88:0)*(1-distance/640));
            e.setRed((e.getRed()*(1-dark)+.07F*dark)*(1-flash)+flash);
            e.setGreen((e.getGreen()*(1-dark)+.035F*dark)*(1-flash)+flash*.94F);
            e.setBlue((e.getBlue()*(1-dark)+.16F*dark)*(1-flash)+flash);
        }
    }
}
