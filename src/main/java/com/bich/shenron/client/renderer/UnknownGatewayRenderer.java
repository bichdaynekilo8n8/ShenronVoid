package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class UnknownGatewayRenderer {

    private UnknownGatewayRenderer() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (ShaderPackState.active() && CinematicRenderPipeline.opaque(event)) drawMain(event);
    }

    static void drawAfterAtmosphere(RenderLevelStageEvent event) {
        if (ShaderPackState.active() || UnknownGatewayPacket.client(Minecraft.getInstance().level) == null) return;
        var target = CinematicRenderPipeline.context().target();
        if (!target.main() || !target.depth()) return;

        // LevelRenderer has restored its model-view before NeoForge dispatches AFTER_LEVEL.
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.mul(event.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            drawMain(event);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void drawMain(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var current = UnknownGatewayPacket.client(level);
        if (level == null || mc.player == null || current == null || !PhenomenonPresentation.clearView(event.getCamera())) return;
        var camera = event.getCamera().getPosition();
        float partial = CinematicRenderPipeline.context().partialTick();
        var existing = current.packet().existing();
        var scene = current.packet().scene();
        long sincePacket = level.getGameTime() - current.receivedAt();
        if (existing != null) draw(event, mc, existing, camera, partial, existing.age(sincePacket, partial));
        if (scene != null) draw(event, mc, scene, camera, partial, scene.age(sincePacket, partial));
    }

    private static void draw(RenderLevelStageEvent event, Minecraft mc, Scene scene, Vec3 camera, float partial, double age) {
        if (!mc.level.hasChunkAt(scene.base())) return;
        var center = Vec3.atBottomCenterOf(scene.base());
        double distance = camera.distanceTo(center);
        boolean opening = scene.stage() == Stage.OPENING;
        boolean failing = scene.stage() == Stage.FAILED || scene.stage() == Stage.CANCELLED;
        boolean preview = scene.stage() == Stage.PREVIEW;
        boolean closing = scene.stage() == Stage.CLOSING;
        double range = Math.min(quality().distance, Math.max(96, mc.options.getEffectiveRenderDistance()*16 + 32));
        if (distance > range) return;
        double radius=2+scene.height()*.74;
        var bounds = new AABB(center, center).inflate(radius, 3, radius).expandTowards(0, scene.height()+3, 0);
        if (!bounds.contains(camera) && event.getFrustum() != null && !event.getFrustum().isVisible(bounds)) return;
        double clock = opening || closing || failing ? age : scene.paused() ? age : mc.level.getGameTime() + partial;
        int detail = reduced() || distance > 60 ? 0 : quality().arcs > 2 && mc.getFps() > 42 ? 2 : 1;
        var spirits = new RelicEnergyRender(event, detail, scene.seed());
        if (opening) ThreeRealmsRitualRenderer.draw(event, mc, scene, camera, age, partial, spirits);
        if (closing || failing) ThreeRealmsRitualRenderer.collapse(scene, age, spirits);
        if (preview) spirits.sigil(RelicEnergyRender.Profile.SILVER, center.add(0,.035,0),
                1.55*scene.heightScale(), .44, clock);
        double spread = aperture(scene, age);
        if (!failing && spread >= .008) {
            double stretch = opening ? .38 + .62 * ease(spread,.015,.72)
                    : closing ? 1 - .88 * ease(age,7,39) : 1;
            double gain = preview ? .46 : (.96 + .04 * Math.sin(clock*.047)) * ease(spread,0,.11);
            GatewaySpiritSurface.draw(event, spirits, scene, spread, stretch, gain, clock, detail, preview);
            if (!preview && !scene.paused()) {
                GatewayLighting.ground(spirits, scene, gain*spread);
                if (stretch > .93 && !reduced())
                    GatewayLightningVfx.rim(mc, spirits, scene, center, spread, gain*.68, clock, distance, closing);
            }
        }
        spirits.flush();
    }

    static double aperture(Scene scene, double age) {
        if (scene.stage() == Stage.PREVIEW) return 1;
        if (scene.stage() == Stage.CANCELLED || scene.stage() == Stage.FAILED) return 0;
        if (scene.stage() == Stage.OPENING) return com.bich.shenron.world.fracture.GatewayRitualTimeline.aperture(scene.duration(), age);
        if (scene.stage() == Stage.CLOSING) return 1-ease(age,0,43);
        return 1;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        var scene = UnknownGatewayPacket.client(mc.level);
        CinematicLights.tick(mc);
        GatewayLighting.tick(mc, scene);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SpatialSoundController.stop(Minecraft.getInstance());
        CinematicLights.clear();
    }

    @SubscribeEvent public static void title(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var received = UnknownGatewayPacket.client(mc.level);
        if (mc.level == null || mc.options.hideGui || received == null) return;
        var scene = received.packet().scene();
        if (scene == null || scene.stage() != Stage.OPEN) return;
        double age = received.age(mc.level.getGameTime(), 0);
        int alpha = (int)(255*ease(age,0,12)*(1-ease(age,59,86)));
        if (alpha < 9) return;
        var gui = event.getGuiGraphics();
        int center = gui.guiWidth()/2, top = Math.max(10,gui.guiHeight()/8);
        var pose = gui.pose();
        pose.pushPose();
        pose.translate(center, top, 0);
        pose.scale(1.25F,1.25F,1);
        gui.drawCenteredString(mc.font, Component.translatable("cinematic.shenronvoid.gateway.title"), 0, 0,
                alpha << 24 | 0xffedcf);
        pose.popPose();
        gui.drawCenteredString(mc.font, Component.translatable("cinematic.shenronvoid.gateway.subtitle"), center,
                top+16, alpha << 24 | 0xbfacf3);
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.ComputeFogColor event) {
        GatewayEnvironment.fog(event);
    }

    @SubscribeEvent
    public static void shake(ViewportEvent.ComputeCameraAngles event) {
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var current = UnknownGatewayPacket.client(level);
        if (level == null || current == null || current.packet().scene() == null || reduced()
                || !CovenantClientConfig.REALITY_SHAKE.get()) return;
        var scene = current.packet().scene();
        if (scene.stage() != Stage.OPENING || scene.paused()) return;
        double age = current.age(level.getGameTime(), (float) event.getPartialTick());
        int hit = strike(scene.duration());
        double distance = event.getCamera().getPosition().distanceTo(Vec3.atBottomCenterOf(scene.base()));
        double time = age-hit-Math.min(8,distance*.12);
        double suspense=ease(age,at(scene.duration(),Phase.SILENCE),hit)*(1-ease(age,hit,hit+2))*.16;
        double strength = (suspense+ease(time,-1,3)*(1-ease(time,3,30)))*(1-ease(distance,5,Math.max(12,scene.height()*6)))
                * CovenantClientConfig.GATEWAY_SHAKE.get() * mc.options.screenEffectScale().get();
        event.setPitch(event.getPitch() + (float)(2.1*strength*Math.sin(age*.71)));
        event.setRoll(event.getRoll() + (float)(1.5*strength*Math.cos(age*.51)));
    }
}
