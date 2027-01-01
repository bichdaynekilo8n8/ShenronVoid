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
import static com.bich.shenron.client.renderer.RelicEnergyRender.Profile.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

final class ThreeRealmsRitualRenderer {
    private static final RelicEnergy[] ENERGIES=RelicEnergy.values();
    private static final Vec3 UP=SkillMeshes.UP;
    private static ItemStack projection;

    private ThreeRealmsRitualRenderer() {}

    static void draw(RenderLevelStageEvent event, Minecraft mc, Scene scene, Vec3 camera, double age,
                     float partial, RelicEnergyRender spirits) {
        var focus = TrinityOrbitSolver.singularity(scene);
        var base = scene.center();
        double clock = canonicalAge(scene.duration(), age);
        double scale = scene.heightScale();
        double distance = camera.distanceTo(focus);
        double returning = ease(clock,666,757);
        if (distance < 70 && (clock < 106 || clock > 662 && clock < 757)) {
            var entity = mc.level.getEntity(scene.carrierId());
            Vec3 hand = entity instanceof Player holder ? RelicHand.destination(holder,scene.offHand(),null,partial) : base;
            if (hand.distanceToSqr(focus) > 22*22) hand = base.add(0,1.2,0);
            double transfer = ease(clock,4,47);
            Vec3 at = hand.lerp(focus,transfer*(1-returning)).add(0,.27*scale*Math.sin(transfer*Math.PI),0);
            project(event.getPoseStack(),mc,scene,at,camera,clock,ease(clock,0,25),returning);
            spirits.sparks(SILVER,at,scale*1.05,.87*(1-returning),clock,true);
        }

        double seal = ease(clock,15,70)*(1-ease(clock,487,523));
        Vec3 floor = base.add(0,.041,0);
        spirits.shroud(floor,scale*5.8,seal*.78,clock);
        spirits.sigil(SILVER,floor,scale*(1.55+2.5*ease(clock,74,230)),seal*.90,clock);
        spirits.pool(ETERNITY,floor,scale*3.4,seal*.35);
        double gathering = ease(clock,53,150)*(1-ease(clock,346,402));
        spirits.sparks(ETERNITY,focus.add(0,-.65*scale,0),scale*4.3,gathering*.77,clock,true);

        double visibility = ease(clock,48,98)*(1-ease(clock,454,480));
        double spacing = scale*(.52+.39*TrinityOrbitSolver.energy(clock));
        if (visibility > .01) for (int lane=0;lane<ENERGIES.length;lane++) {
            final int index=lane;
            var shade=of(ENERGIES[lane]);
            var at=TrinityOrbitSolver.opening(scene,lane,age);
            var previous=TrinityOrbitSolver.opening(scene,lane,age-2);
            Vec3 heading=at.subtract(previous).normalize();
            spirits.core(shade,at,heading,spacing,1.55,visibility,clock);
            spirits.sparks(shade,at,spacing*2.4,visibility*.8,clock+lane*11,lane!=1);
            double span=11+12*ease(clock,180,390);
            spirits.ribbon(shade,t -> TrinityOrbitSolver.opening(scene,index,age-span*t),
                    spacing*.67,visibility*.94,age);
            double ion=ease(clock,251,369)*(1-ease(clock,397,466));
            if (!reduced() && distance<44 && ion>.01 && ((long)clock/9+lane)%3==0)
                GatewayLightningVfx.bolt(mc,spirits,scene,820+lane,at,
                        TrinityOrbitSolver.opening(scene,(lane+1)%3,age),.18*scale,ion*.46,clock,
                        scene.seed()+lane+(long)clock/9);
        }

        double compression=ease(clock,372,484)*(1-ease(clock,521,545));
        double radius=scale*(1.52-1.10*ease(clock,423,510));
        spirits.core(SILVER,focus,UP,radius,1.2,compression,clock);
        spirits.sparks(SILVER,focus,scale*3.4,compression,clock,true);
        double shock=ease(clock,519,525)*(1-ease(clock,529,568));
        if (shock>.01) {
            double size=scale*(1.2+7*ease(clock,521,555));
            spirits.sigil(SILVER,ground(mc,base,1.1),size,shock*(reduced()?.46:.83),clock);
            spirits.core(ETERNITY,focus,UP,scale*1.13,2.2,shock*.80,clock);
            spirits.sparks(SILVER,focus,size,shock,clock,false);
        }

        double split=ease(clock,519,526)*(1-ease(clock,561,620));
        if (split>.01 && distance<75) {
            for (int lane=0;lane<3;lane++) {
                double reach=ease(clock,520+lane*8,566);
                var end=GatewayLightningVfx.edge(scene,base,.19+lane*.31,lane==1?-1:1,.4+.65*reach);
                GatewayLightningVfx.fracture(spirits,focus,focus.lerp(end,reach),.14*scale,split,clock,scene.seed()+lane*41);
            }
        }

        double weave=ease(clock,657,681)*(1-ease(clock,735,760));
        if (weave>.01 && distance<65) for (int lane=0;lane<3;lane++) {
            double t=ease(clock,655+lane*8,739);
            var edge=GatewayLightningVfx.edge(scene,base,.24+lane*.23,lane==1?-1:1,Math.max(.2,t));
            var tint=of(ENERGIES[lane]);
            spirits.ribbon(tint,u -> focus.lerp(edge,Math.max(0,t-.25*u)),spacing*.33,weave,clock);
            spirits.core(tint,focus.lerp(edge,t),edge.subtract(focus),spacing*.66,1.65,weave,clock);
        }
    }

    static void collapse(Scene scene, double age, RelicEnergyRender spirits) {
        boolean closing=scene.stage()==Stage.CLOSING;
        double end=closing?CLOSE:FAILURE;
        var focus=TrinityOrbitSolver.singularity(scene);
        double scale=scene.heightScale();
        double heart=(closing?ease(age,5,20):.65)*(1-ease(age,end*.52,end));
        spirits.core(SILVER,focus,UP,scale,1.48,heart,age);
        spirits.sparks(SILVER,focus,scale*3.1,heart,age,closing);
        spirits.shroud(scene.center(),scale*3.7,heart,age);
        spirits.sigil(ETERNITY,scene.center().add(0,.041,0),scale*(3.1-age/end*1.5),heart,age);
        double glow=(closing?ease(age,16,29):.91)*(1-ease(age,end*.64,end));
        for (int lane=0;lane<3;lane++) {
            final int index=lane;
            var at=TrinityOrbitSolver.retreat(scene,lane,age);
            var tint=of(ENERGIES[lane]);
            spirits.core(tint,at,UP,scale*.64,1.5,glow,age);
            spirits.ribbon(tint,t -> TrinityOrbitSolver.retreat(scene,index,Math.max(0,age-t*9)),scale*.34,glow,age);
        }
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
