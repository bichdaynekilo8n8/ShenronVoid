package com.bich.shenron.client.renderer;

import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.TrinityOrbitSolver;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

final class ThreeRealmsRitualRenderer {
    private static final RelicEnergy[] ENERGIES=RelicEnergy.values();
    private static final Vec3 UP=SkillMeshes.UP;
    private static ItemStack projection;

    private ThreeRealmsRitualRenderer() {}

    static void preview(Scene scene, Vec3 center, double time) {
        // Textured decal and translucent rim mark the server-validated aperture only.
        model(GATEWAY_SIGIL,scene,32,center.add(0,.024,0),SkillMeshes.FORWARD,
                1.55*scene.heightScale(),1,1.55*scene.heightScale(),.24,time);
    }

    static void draw(RenderLevelStageEvent event,Minecraft mc,Scene scene,Vec3 camera,double age,float partial) {
        var focus=TrinityOrbitSolver.singularity(scene);
        double canonical=canonicalAge(scene.duration(),age);
        double scale=scene.heightScale();
        double distance=camera.distanceTo(focus);
        double opening=ease(canonical,0,25);
        double returning=ease(canonical,666,757);
        if (distance<70 && (canonical<106 || canonical>662 && canonical<757)) {
            var entity=mc.level.getEntity(scene.carrierId());
            var hand=entity instanceof Player holder?RelicHand.destination(holder,scene.offHand(),null,partial):focus;
            // A distant carrier receives the matching hand pulse rather than a projection crossing the map.
            if (hand.distanceToSqr(focus)>22*22) hand=focus.add(0,-.42*scene.height(),0);
            double transfer=ease(canonical,4,47);
            Vec3 at=hand.lerp(focus,transfer*(1-returning)).add(0,.27*scale*Math.sin(transfer*Math.PI),0);
            project(event.getPoseStack(),mc,scene,at,camera,canonical,opening,returning);
        }

        double orbit=TrinityOrbitSolver.energy(canonical);
        double visibility=ease(canonical,48,98)*(1-ease(canonical,454,480));
        double spacing=scale*(.49+.32*orbit);
        var tapes=new RelicEnergyRender(event,quality().arcs>2?2:1,scene.seed());
        if (visibility>.01) {
            for (int lane=0;lane<3;lane++) {
                final int core=lane;
                var at=TrinityOrbitSolver.opening(scene,lane,age);
                var velocity=at.subtract(TrinityOrbitSolver.opening(scene,lane,age-2));
                var heading=velocity.lengthSqr()<.0001?UP:velocity.normalize();
                var material=RelicEnergyRender.Profile.of(ENERGIES[lane]);
                model(CORE[lane],scene,41+lane,at,heading,spacing,spacing*1.36,spacing,visibility,canonical);
                model(AURA[lane],scene,51+lane,at,heading,spacing*1.68,spacing*1.35,spacing*1.68,visibility*.46,canonical);
                double span=11+12*ease(canonical,180,390);
                tapes.ribbon(material,t -> TrinityOrbitSolver.opening(scene,core,age-span*t),spacing*.34,visibility*.77,age);
                long tick=mc.level.getGameTime();
                if (!scene.paused() && distance<43 && (tick+lane*5)% (reduced()?18:10)==0)
                    burst(mc.level,IONS[lane],scene,61+lane,tick,at,heading);
                double ion=ease(canonical,251,369)*(1-ease(canonical,397,466));
                if (distance<44 && ion>.01 && (tick/9+lane)%3==0)
                    GatewayLightningVfx.bolt(mc,scene,820+lane,at,
                            TrinityOrbitSolver.opening(scene,(lane+1)%3,age),.12+.1*scale,ion*.51,age,scene.seed()+lane);
            }
        }
        tapes.flush();

        double compression=ease(canonical,372,485)*(1-ease(canonical,520,538));
        double silence=ease(canonical,474,493)*(1-ease(canonical,513,520));
        double pulse=(.86+.14*Math.cos(canonical*.178))*compression;
        if (pulse>.01) {
            double radius=scale*(1.8-1.15*ease(canonical,423,510));
            model(GATEWAY_HORIZON,scene,73,focus,UP,radius,radius,radius,pulse,canonical);
            model(GATEWAY_CORE_CONVERGENCE,scene,74,focus,UP,radius*1.07,radius*1.12,radius*1.07,
                    compression*(.31+.31*silence),canonical);
            FractureLens.skill(focus,radius*4.8*scale,compression*.39,canonical,true);
        }

        double shock=ease(canonical,519,525)*(1-ease(canonical,528,562));
        if (shock>.01) {
            var floor=ground(mc,scene.center(),Math.min(2,scene.height()*.4));
            double size=scale*(1.2+9*ease(canonical,521,555));
            model(GATEWAY_SHOCK,scene,79,floor,SkillMeshes.FORWARD,size,1,size,shock*(reduced()?.38:.72),canonical);
            FractureLens.skill(focus,1.5*size,shock*.49,canonical,false);
        }

        double fracture=ease(canonical,519,526)*(1-ease(canonical,558,614));
        if (fracture>.01 && distance<75)
            model(GATEWAY_FRACTURE,scene,82,focus,Vec3.atLowerCornerOf(scene.facing().getNormal()),
                    scale*(.58+ease(canonical,521,578)),scale,1,fracture*(reduced()?.65:1),canonical);

        double weave=ease(canonical,657,681)*(1-ease(canonical,735,760));
        if (weave>.01 && distance<65) for (int lane=0;lane<3;lane++) {
            double t=ease(canonical,655+lane*8,739);
            var edge=GatewayLightningVfx.edge(scene,scene.center(),.24+lane*.23,lane==1?-1:1,Math.max(.2,t));
            var at=focus.lerp(edge,t);
            model(CORE[lane],scene,91+lane,at,edge.subtract(focus),spacing*.41,spacing,spacing*.41,weave*.68,canonical);
        }
    }

    static void collapse(RenderLevelStageEvent event,Scene scene,double age) {
        boolean closing=scene.stage()==Stage.CLOSING;
        double end=closing?CLOSE:FAILURE;
        var focus=TrinityOrbitSolver.singularity(scene);
        double scale=scene.heightScale();
        double heart=(closing?ease(age,5,20):.65)*(1-ease(age,end*.52,end));
        if (heart>.01) model(GATEWAY_HORIZON,scene,113,focus,UP,scale,scale,scale,heart,age);
        var tapes=new RelicEnergyRender(event,1,scene.seed());
        double glow=(closing?ease(age,16,29):.91)*(1-ease(age,end*.64,end));
        for (int lane=0;lane<3;lane++) {
            final int core=lane;
            var at=TrinityOrbitSolver.retreat(scene,lane,age);
            var material=RelicEnergyRender.Profile.of(ENERGIES[lane]);
            model(CORE[lane],scene,105+lane,at,UP,scale*.64,scale*.75,scale*.64,glow,age);
            tapes.ribbon(material,t -> TrinityOrbitSolver.retreat(scene,core,Math.max(0,age-t*9)),
                    scale*.22,glow*.72,age);
        }
        tapes.flush();
        FractureLens.skill(focus,scene.height()*.36,heart*.22,age,true);
    }

    private static void project(PoseStack pose, Minecraft mc, Scene scene, Vec3 at, Vec3 camera,
                                double age, double launch, double returning) {
        float scale = (float) (.28 + 1.27*launch*(1-returning));
        if (launch < .015 || returning > .992) return;
        if (projection == null) {
            projection = new ItemStack(ModItems.SKYFRACTURE_RELIC.get());
            projection.set(RelicComponents.ENERGY.get(), RelicEnergy.ALL);
        }
        pose.pushPose();
        try {
            var delta = at.subtract(camera);
            pose.translate(delta.x, delta.y, delta.z);
            pose.mulPose(Axis.YP.rotation((float) (age*.049)));
            pose.scale(scale, scale, scale);
            mc.getItemRenderer().renderStatic(projection, ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, CinematicMaterials.SHEETS, mc.level, (int)scene.seed());
            CinematicMaterials.SHEETS.endBatch();
        } finally {
            pose.popPose();
        }
    }
}
