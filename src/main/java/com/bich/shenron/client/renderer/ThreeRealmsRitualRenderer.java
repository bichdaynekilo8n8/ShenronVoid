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

    static void draw(RenderLevelStageEvent event,Minecraft mc,Scene scene,Vec3 camera,double age,float partial) {
        var focus=TrinityOrbitSolver.singularity(scene);
        double canonical=canonicalAge(scene.duration(),age);
        double scale=scene.heightScale();
        double distance=camera.distanceTo(focus);
        if (distance < 82) GatewayLightningVfx.storm(event,scene,canonical);
        var floor = scene.center().add(0,.33,0);
        if (distance < 85) {
            var entity = mc.level.getEntity(scene.carrierId());
            var hand = entity instanceof Player holder ? RelicHand.destination(holder,scene.offHand(),null,partial) : floor;
            if (hand.distanceToSqr(floor) > 32*32) hand = floor;
            Vec3 launch = scene.launch() == null ? hand : scene.launch();
            double rise = ease(canonical,260,358);
            double back = ease(canonical,800,896);
            project(event.getPoseStack(),mc,scene,projectionPoint(launch,floor,focus,hand,canonical),camera,canonical,
                    1+.67*rise*(1-back),back);
            double rune = ease(canonical,45,72)*(1-ease(canonical,265,350));
            if (rune > .01) model(GATEWAY_SIGIL,scene,32,floor.add(0,-.29,0),SkillMeshes.FORWARD,
                    scale*(1.1+1.5*ease(canonical,55,150)),1,scale*(1.1+1.5*ease(canonical,55,150)),rune*.56,canonical);
        }
        double orbit=TrinityOrbitSolver.energy(canonical);
        double visibility=ease(canonical,360,399)*(1-ease(canonical,614,639));
        double spacing=scale*(.49+.32*orbit);
        var tapes=new RelicEnergyRender(event,quality().arcs>2?2:1,scene.seed());
        if (visibility>.01) {
            var matrix=event.getPoseStack().last().pose();
            var right=new Vec3(event.getCamera().getLeftVector());
            var up=new Vec3(event.getCamera().getUpVector());
            for (int lane=0;lane<3;lane++) {
                final int core=lane;
                var at=TrinityOrbitSolver.opening(scene,lane,age);
                var velocity=at.subtract(TrinityOrbitSolver.opening(scene,lane,age-2));
                var heading=velocity.lengthSqr()<.0001?UP:velocity.normalize();
                var material=RelicEnergyRender.Profile.of(ENERGIES[lane]);
                model(CORE[lane],scene,41+lane,at,heading,spacing,spacing*1.36,spacing,visibility,canonical);
                model(AURA[lane],scene,51+lane,at,heading,spacing*1.68,spacing*1.35,spacing*1.68,visibility*.46,canonical);
                double span=13+17*ease(canonical,460,590);
                tapes.ribbon(material,t -> TrinityOrbitSolver.opening(scene,core,age-span*t),spacing*.34,visibility*.77,age);
                GatewayRiftMesh.ribbon(matrix,camera,t -> TrinityOrbitSolver.opening(scene,core,age-span*t),
                        spacing*.30,COLORS[lane],visibility,distance<45 && !reduced()?12:6);
                var glow=NativeRelicVfx.out(NativeRelicVfx.PLASMA);
                double glint=spacing*(.16+.045*material.pulse(age,0));
                var near=at.add(camera.subtract(at).normalize().scale(spacing*.53)).subtract(camera);
                NativeRelicVfx.diamond(glow,matrix,near,right.scale(glint*2.3),up.scale(glint*2.3),
                        NativeRelicVfx.color(COLORS[lane],visibility*.42));
                NativeRelicVfx.diamond(glow,matrix,near,right.scale(glint*.52),up.scale(glint),
                        NativeRelicVfx.color(0xfff6ff,visibility*.86));
                long tick=mc.level.getGameTime();
                double ion=ease(canonical,461,545)*(1-ease(canonical,589,639));
                if (distance<50 && ion>.01 && (tick/7+lane)%3==0)
                    GatewayLightningVfx.bolt(event,mc,at,TrinityOrbitSolver.opening(scene,(lane+1)%3,age),
                            .033+.04*scale,ion*.57,scene.seed()+lane+tick/7);
            }
            NativeRelicVfx.flush();
        }
        tapes.flush();

        double compression=ease(canonical,584,640)*(1-ease(canonical,785,825));
        double silence=ease(canonical,625,644)*(1-ease(canonical,688,700));
        double pulse=(.86+.14*Math.cos(canonical*.178))*compression;
        if (pulse>.01) {
            double radius=scale*(.68-.51*ease(canonical,602,640));
            model(GATEWAY_HORIZON,scene,73,focus,UP,radius,radius,radius,pulse,canonical);
            model(GATEWAY_CORE_CONVERGENCE,scene,74,focus,UP,radius*1.07,radius*1.12,radius*1.07,
                    compression*(.31+.31*silence),canonical);
            FractureLens.skill(focus,radius*4.8*scale,compression*.39,canonical,true);
        }

        double shock=ease(canonical,699,706)*(1-ease(canonical,712,745));
        if (shock>.01) {
            var landing=ground(mc,scene.center(),Math.min(2,scene.height()*.4));
            double size=scale*(1.2+9*ease(canonical,701,741));
            model(GATEWAY_SHOCK,scene,79,landing,SkillMeshes.FORWARD,size,1,size,shock*(reduced()?.38:.72),canonical);
            FractureLens.skill(focus,1.5*size,shock*.49,canonical,false);
        }

        crack(event,scene,focus,canonical);
        double weave=ease(canonical,786,819)*(1-ease(canonical,867,898));
        if (weave>.01 && distance<65) for (int lane=0;lane<3;lane++) {
            double t=ease(canonical,797+lane*8,879);
            var edge=GatewayLightningVfx.edge(scene,scene.center(),.24+lane*.23,lane==1?-1:1,Math.max(.2,t));
            var at=focus.lerp(edge,t);
            model(CORE[lane],scene,91+lane,at,edge.subtract(focus),spacing*.41,spacing,spacing*.41,weave*.68,canonical);
        }
    }

    private static void crack(RenderLevelStageEvent event, Scene scene, Vec3 focus, double clock) {
        double gain = ease(clock,640,682) * (1-ease(clock,728,770));
        if (gain <= .01) return;
        var side = Vec3.atLowerCornerOf(scene.facing().getCounterClockWise().getNormal());
        var matrix = event.getPoseStack().last().pose();
        Vec3 camera = event.getCamera().getPosition();
        int branches = GatewayVfx.reduced() ? 3 : 6;
        for (int i=0;i<branches;i++) {
            double a = .7 + i * 2.399963;
            var end = focus.add(side.scale(Math.cos(a)*scene.height()*.68*gain))
                    .add(0,Math.sin(a)*scene.height()*.63*gain,0);
            GatewayRiftMesh.bolt(matrix,camera,focus,end,scene.seed()+i*53L,.031,gain*.85);
        }
        NativeRelicVfx.flush();
    }

    static Vec3 flight(Vec3 from, Vec3 to, double t, double lift) {
        var a = from.lerp(to,.21).add(0,lift,0);
        var b = from.lerp(to,.82).add(0,lift*.84,0);
        return from.lerp(a,t).lerp(a.lerp(b,t),t).lerp(a.lerp(b,t).lerp(b.lerp(to,t),t),t);
    }

    private static Vec3 projectionPoint(Vec3 launch,Vec3 floor,Vec3 focus,Vec3 hand,double age) {
        if (age < 60) return flight(launch,floor,ease(age,0,60),.88);
        if (age >= 800) return flight(focus,hand,ease(age,800,896),1.4);
        double rise=ease(age,260,358);
        double sway=rise*(1-ease(age,755,800));
        return floor.lerp(focus,rise).add(Math.sin(age*.115)*.095*sway,.18*Math.sin(age*.081)*sway,0);
    }

    static void collapse(RenderLevelStageEvent event,Scene scene,double age) {
        boolean closing=scene.stage()==Stage.CLOSING;
        double end=closing?CLOSE:FAILURE;
        var focus=TrinityOrbitSolver.singularity(scene);
        double scale=scene.heightScale();
        var mc=Minecraft.getInstance();
        var camera=event.getCamera().getPosition();
        Vec3 hand=null;
        if (mc.level.getEntity(scene.carrierId()) instanceof Player holder) {
            var target=RelicHand.destination(holder,scene.offHand(),null,CinematicRenderPipeline.context().partialTick());
            if (target.distanceToSqr(focus)<32*32) hand=target;
            if (!closing && hand!=null) {
                double previous=scene.collapseAt();
                Vec3 floor=scene.center().add(0,.33,0);
                Vec3 start=projectionPoint(scene.launch()==null ? hand : scene.launch(),floor,focus,hand,previous);
                double progress=ease(age,0,end);
                project(event.getPoseStack(),mc,scene,flight(start,hand,progress,.73),camera,previous+age,1,progress);
            }
        }
        double heart=(closing?ease(age,5,20):.65)*(1-ease(age,end*.52,end));
        if (heart>.01) model(GATEWAY_HORIZON,scene,113,focus,UP,scale,scale,scale,heart,age);
        var tapes=new RelicEnergyRender(event,1,scene.seed());
        double glow=(closing?ease(age,16,29):.91)*(1-ease(age,end*.64,end));
        Vec3 returnTo=closing ? hand : null;
        for (int lane=0;lane<3;lane++) {
            final int core=lane;
            var at=retreat(scene,lane,age,returnTo);
            var material=RelicEnergyRender.Profile.of(ENERGIES[lane]);
            model(CORE[lane],scene,105+lane,at,UP,scale*.64,scale*.75,scale*.64,glow,age);
            tapes.ribbon(material,t -> retreat(scene,core,Math.max(0,age-t*9),returnTo),
                    scale*.22,glow*.72,age);
        }
        tapes.flush();
        FractureLens.skill(focus,scene.height()*.36,heart*.22,age,true);
    }

    private static Vec3 retreat(Scene scene,int lane,double age,Vec3 hand) {
        var from=TrinityOrbitSolver.retreat(scene,lane,age);
        return hand==null ? from : flight(from,hand,ease(age,34,56),.52);
    }

    private static void project(PoseStack pose, Minecraft mc, Scene scene, Vec3 at, Vec3 camera,
                                double age, double launch, double returning) {
        float scale = (float)(.85 * launch);
        if (returning > .995) return;
        if (projection == null) {
            projection = new ItemStack(ModItems.SKYFRACTURE_RELIC.get());
            projection.set(RelicComponents.ENERGY.get(), RelicEnergy.ALL);
        }
        pose.pushPose();
        double previousShell = SkyfractureRelicRenderer.gatewayShell;
        SkyfractureRelicRenderer.gatewayShell = ease(age,275,359) * (1-ease(age,799,876)) * (1-returning);
        try {
            var delta = at.subtract(camera);
            pose.translate(delta.x, delta.y, delta.z);
            pose.mulPose(Axis.YP.rotation((float)(age*.035)));
            pose.mulPose(Axis.ZP.rotation((float)(.16*Math.sin(age*.093)*(1-returning))));
            pose.scale(scale, scale, scale);
            mc.getItemRenderer().renderStatic(projection, ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, CinematicMaterials.SHEETS, mc.level, (int)scene.seed());
            CinematicMaterials.SHEETS.endBatch();
        } finally {
            SkyfractureRelicRenderer.gatewayShell = previousShell;
            pose.popPose();
        }
    }
}
