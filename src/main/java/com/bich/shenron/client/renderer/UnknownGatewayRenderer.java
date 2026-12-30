package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GatewayGeometry;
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
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import com.bich.shenron.world.fracture.UnknownGateway;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.FORWARD;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class UnknownGatewayRenderer {

    private UnknownGatewayRenderer() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.opaque(event)) return;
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
        var center = Vec3.atBottomCenterOf(scene.base());
        Vec3 normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
        double distance = camera.distanceTo(center);
        boolean opening = scene.stage() == Stage.OPENING;
        boolean failing = scene.stage() == Stage.FAILED;
        boolean preview = scene.stage() == Stage.PREVIEW || scene.stage() == Stage.CLOSE_PREVIEW;
        boolean closing = scene.stage() == Stage.CLOSING;
        double range = Math.min(quality().distance, Math.max(96, mc.options.getEffectiveRenderDistance()*16 + 32));
        if (distance > range) return;
        double radius = opening || failing ? 41 : preview ? 16 : 7;
        var bounds = new AABB(center, center).inflate(radius, 3, radius).expandTowards(0, opening || failing ? 85 : 14, 0);
        if (!bounds.contains(camera) && event.getFrustum() != null && !event.getFrustum().isVisible(bounds)) return;
        double clock = opening || closing || failing ? age : mc.level.getGameTime() + partial;
        if (opening) ThreeRealmsRitualRenderer.draw(event.getPoseStack(), mc, scene, center, camera, age, clock, partial);
        if (preview) ThreeRealmsRitualRenderer.preview(scene, center, clock);
        if (failing) {
            ThreeRealmsRitualRenderer.failure(mc, scene, center, age);
            return;
        }
        double spread = aperture(scene, age);
        if (spread < .008) return;
        double breathing = .88 + .12*Math.sin(clock*.10);
        double alpha = preview ? .70 : (.68 + .26*(1-ease(distance, 11, 55)))*breathing;
        double x = spread * (scene.legacy() ? .295 : 1), y = scene.legacy() ? 2.65/11 : 1;
        if (!scene.immersive() && !preview) model(GATEWAY_VEIL, scene, 701, center, normal, x,y,1, alpha, clock);
        model(GATEWAY_RIM, scene, 700, center, normal, x,y,1, alpha, clock);
        if (preview || scene.paused()) return;
        model(GATEWAY_IMPACT_ETERNITY, scene, 705, center.add(0,.044,0), FORWARD, 5.0*spread,1,5.0*spread,alpha*.70,clock);
        GatewayLightningVfx.rim(mc, scene, center, spread, alpha, clock, distance, closing);
        if (distance < 49 && quality().arcs > 1) {
            for (int i = 0; i < 2; i++) {
                int side = i == 0 ? -1 : 1;
                var tangent = Vec3.atLowerCornerOf(scene.facing().getCounterClockWise().getNormal());
                var fog = center.add(tangent.scale((2.6 + .5*Math.sin(clock*.09+i))*side*spread)).add(0,.23,0);
                model(GATEWAY_WIND, scene, 706+i, fog, normal, 3.1*spread,.64,1.4,alpha*.58,clock);
                if (distance < 31) {
                    var crystal = GatewayLightningVfx.edge(scene, center, .38+.24*i+.06*Math.sin(clock*.07+i),side,spread)
                            .add(tangent.scale(.55*side)).add(normal.scale(.37*Math.cos(clock*.05+i)));
                    model(GATEWAY_CORE_ETERNITY, scene, 714+i, crystal, new Vec3(Math.cos(clock*.048),.37,Math.sin(clock*.048)),
                            .29,.46,.29,alpha*.80,clock);
                }
            }
        }
        if (closing && scene.carrierId() != 0
                && mc.level.getEntity(scene.carrierId()) instanceof net.minecraft.world.entity.player.Player holder) {
            var hand = RelicHand.destination(holder, RelicHand.offHand(holder), null, partial);
            double drift = ease(age,26,CLOSE);
            var transfer = center.add(0,y*4,0).lerp(hand,drift);
            if (transfer.distanceToSqr(center) <= 25*25)
                model(GATEWAY_CORE_CONVERGENCE, scene, 719, transfer, normal, .58,.58,.58,
                        ease(age,12,37)*(1-ease(age,83,CLOSE)), age);
        }
        if (distance < 52 && (long)clock % (distance < 6 ? 6 : 15) == 0) {
            var edge = GatewayLightningVfx.edge(scene, center, .13 + .21*GatewayLightningVfx.unit((long)clock), 1, spread);
            burst(mc.level, CombatBursts.Cue.GATEWAY_MIST, scene, 708, (long)clock, edge,
                    center.add(0,1.3,0).subtract(edge));
        }
        if ((scene.stage() == Stage.OPEN || scene.stage() == Stage.RETURN) && age < 247 && distance < 56
                && (long)age % 11 == 0) {
            var edge = GatewayLightningVfx.edge(scene, center, .17+.70*GatewayLightningVfx.unit((long)age),
                    (long)age % 2 == 0 ? -1 : 1, spread);
            burst(mc.level, CombatBursts.Cue.GATEWAY_SPARK, scene, 712, (long)age, edge,
                    center.add(0,5,0).subtract(edge));
        }
        if (scene.stage() == Stage.OPEN && scene.carrierId() != 0) {
            int elapsed = (int)mc.level.getGameTime() - scene.carrierId();
            if (elapsed >= 0 && elapsed < 12) {
                var apex = center.add(0, GatewayGeometry.HEIGHT * y, 0);
                GatewayLightningVfx.bolt(mc, scene, 720, apex.add(-3, 44, 2), apex, 1.3,
                        1-ease(elapsed, 0, 12), clock, scene.seed());
            }
        }
    }

    static double aperture(Scene scene, double age) {
        if (scene.stage() == Stage.OPENING) return com.bich.shenron.world.fracture.GatewayRitualTimeline.aperture(scene.duration(), age);
        if (scene.stage() == Stage.CLOSING) return 1-ease(age, 0, CLOSE);
        return 1;
    }

    public static boolean portalPass() {
        return UnknownGateway.immersiveAvailable() && PortalPass.active();
    }

    static int portalDepth() {
        return UnknownGateway.immersiveAvailable() ? PortalPass.depth() : 0;
    }

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        if (UnknownGateway.immersiveAvailable()) PortalPass.register();
    }

    private static final class PortalPass {
        static void register() {
            NeoForge.EVENT_BUS.addListener(PortalPass::limitRecursion);
        }

        private static void limitRecursion(qouteall.imm_ptl.core.render.renderer.PortalRenderer.PortalRenderingPredicateEvent event) {
            if (active() && (UnknownGateway.immersiveTag(event.portal.portalTag)
                    || UnknownGateway.immersiveTag(qouteall.imm_ptl.core.render.context_management.PortalRendering
                    .getRenderingPortal().portalTag))) event.setCanRender(false);
        }

        static boolean active() { return qouteall.imm_ptl.core.render.context_management.PortalRendering.isRendering(); }
        static int depth() { return qouteall.imm_ptl.core.render.context_management.PortalRendering.getPortalLayer(); }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (portalPass() || mc.isPaused()) return;
        var scene = UnknownGatewayPacket.client(mc.level);
        CinematicLights.tick(mc);
        GatewayLighting.tick(mc, scene);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SpatialSoundController.stop(Minecraft.getInstance());
        CinematicLights.clear();
        GatewayVfx.clear();
    }

    @SubscribeEvent public static void title(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var received = UnknownGatewayPacket.client(mc.level);
        if (mc.level == null || mc.options.hideGui || received == null || portalPass()) return;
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
                alpha << 24 | 0xf0dcff);
        pose.popPose();
        gui.drawCenteredString(mc.font, Component.translatable("cinematic.shenronvoid.gateway.subtitle"), center,
                top+16, alpha << 24 | 0xc989ff);
    }

    static float daylight(float daylight, Minecraft mc) {
        if (portalPass() || mc.level == null || !mc.gameRenderer.getMainCamera().isInitialized()) return daylight;
        var received = UnknownGatewayPacket.client(mc.level);
        if (received == null || received.packet().scene() == null || received.packet().scene().stage() != Stage.OPENING)
            return daylight;
        var scene = received.packet().scene();
        double range = mc.gameRenderer.getMainCamera().getPosition().distanceTo(Vec3.atBottomCenterOf(scene.base()));
        double darkness = ThreeRealmsRitualRenderer.darkness(scene, received.age(mc.level.getGameTime(), 0));
        return daylight * (float)(1 - darkness*(reduced() ? .39 : .66)*(1-ease(range, 24, 130)));
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.ComputeFogColor event) {
        if (portalPass()) return;
        var level = Minecraft.getInstance().level;
        var received = UnknownGatewayPacket.client(level);
        if (level == null || received == null || received.packet().scene() == null) return;
        var scene = received.packet().scene();
        var center = Vec3.atBottomCenterOf(scene.base());
        double distance = event.getCamera().getPosition().distanceTo(center);
        double darkness = scene.stage() == Stage.OPENING
                ? ThreeRealmsRitualRenderer.darkness(scene, received.age(level.getGameTime(), (float)event.getPartialTick()))
                    * (1-ease(distance, 25, 140))
                : (scene.stage() == Stage.OPEN || scene.stage() == Stage.RETURN ? .39*(1-ease(distance, 2, 22)) : 0);
        if (darkness <= .001) return;
        float dim = (float)(darkness * (reduced() ? .48 : .77));
        event.setRed(event.getRed()*(1-dim) + .07F*dim);
        event.setGreen(event.getGreen()*(1-dim) + .015F*dim);
        event.setBlue(event.getBlue()*(1-dim) + .19F*dim);
    }

    @SubscribeEvent
    public static void shake(ViewportEvent.ComputeCameraAngles event) {
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var current = UnknownGatewayPacket.client(level);
        if (level == null || current == null || current.packet().scene() == null || portalPass() || reduced()
                || !CovenantClientConfig.REALITY_SHAKE.get()) return;
        var scene = current.packet().scene();
        if (scene.stage() != Stage.OPENING || scene.paused()) return;
        double age = current.age(level.getGameTime(), (float) event.getPartialTick());
        int hit = strike(scene.duration());
        double distance = event.getCamera().getPosition().distanceTo(Vec3.atBottomCenterOf(scene.base()));
        double time = age-hit-Math.min(8,distance*.12);
        double strength = ease(time, -1, 3)*(1-ease(time, 3, 39))*(1-ease(distance, 8, 72))
                * CovenantClientConfig.GATEWAY_SHAKE.get() * mc.options.screenEffectScale().get();
        event.setPitch(event.getPitch() + (float)(2.1*strength*Math.sin(age*.71)));
        event.setRoll(event.getRoll() + (float)(1.5*strength*Math.cos(age*.51)));
    }
}
