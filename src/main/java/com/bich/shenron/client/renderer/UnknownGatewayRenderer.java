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
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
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
        if (!mc.level.hasChunkAt(scene.base())) return;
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
        if (scene.stage() == Stage.CLOSE_PREVIEW) return;
        double breathing = .955 + .045 * Math.sin(clock * .047);
        double alpha = preview ? .65 : breathing * ease(spread, 0, .11);
        double x = spread * (scene.legacy() ? .295 : 1);
        double height = scene.legacy() ? 2.65 : GatewayGeometry.HEIGHT;
        double stretch = opening ? .38 + .62 * ease(spread, .015, .72)
                : closing ? 1 - .88 * ease(age, 37, CLOSE) : 1;
        double y = height * stretch / GatewayGeometry.HEIGHT;
        Vec3 base = center.add(0, height * (1 - stretch) * .47, 0);
        var tangent = Vec3.atLowerCornerOf(scene.facing().getCounterClockWise().getNormal());
        var view = camera.subtract(center);
        var towardCamera = normal.scale(Math.copySign(1, view.dot(normal)));
        double parallax = Math.clamp(view.normalize().dot(tangent) * .16, -.16, .16) * spread;
        if (!preview) {
            double coreOpacity = opening || closing ? ease(spread, .06, .62) : 1;
            model(GATEWAY_ABYSS_SURFACE, scene, 701, base.subtract(towardCamera.scale(.045)), normal,
                    x, y, 1, coreOpacity, clock * .16);
            model(GATEWAY_NEBULA_SURFACE, scene, 702,
                    base.add(towardCamera.scale(.027)).add(tangent.scale(parallax * .47)),
                    normal, .94 * x, .997 * y, 1, .82 * alpha, clock * .22 + 4);
            if (distance < 96) {
                model(GATEWAY_ISLANDS, scene, 703, base.add(towardCamera.scale(.072)).add(tangent.scale(parallax)),
                        normal, .88 * x, .994 * y, 1, .91 * alpha, clock * .15);
            }
        }
        model(GATEWAY_RIM, scene, 700, base.add(towardCamera.scale(.10)), normal,
                x * (.993 + .009 * Math.sin(clock * .056)), y, 1, alpha, clock * .20);
        if (preview || scene.paused()) return;
        GatewayLighting.ground(scene, alpha * spread, clock);
        if (stretch > .93)
            GatewayLightningVfx.rim(mc, scene, center, spread, alpha * .68, clock, distance, closing);
        if (distance < 44) {
            int shards = Math.min(2 + quality().arcs, distance < 22 ? 7 : 3);
            for (int i = 0; i < shards; i++) {
                double phase = (i + 1) * 2.39996;
                double loop = clock * (.018 + .002 * i) + phase;
                double approach = closing ? ease(age, 4 + i * 2, 83) : .56 + .44 * Math.sin(loop);
                double orbit = spread * (2.6 + .9 * Math.sin(phase)) * (1 - .88 * approach);
                double side = Math.sin(phase) < 0 ? -1 : 1;
                double elevation = height * (.22 + i * .095 + .09 * Math.sin(loop));
                var crystal = center.add(tangent.scale(side * (.8 * spread + orbit)))
                        .add(normal.scale(Math.sin(loop * .81) * orbit * .74))
                        .add(0, elevation * (1 - .48 * approach) + height * .35 * approach, 0);
                double size = (.32 + .17 * Math.cos(phase)) * (closing ? 1 - .88 * approach : 1);
                var rotation = new org.joml.Quaternionf().rotationXYZ((float) (loop + phase),
                        (float) (loop * 1.3), (float) (phase + Math.sin(loop)));
                SovereignAssetRenderer.submitRotated(GATEWAY_SHARD, key(scene, 725 + i), crystal, rotation,
                        size, size, size, alpha * (1 - .74 * approach),
                        SkillMeshes.Priority.BODY, camera.distanceTo(crystal));
            }
        }
        if (distance < 37) {
            long tick = mc.level.getGameTime();
            int cadence = quality().arcs < 2 ? 54 : 32;
            long offset = tick + (scene.seed() & 31);
            if (offset % cadence == 0 && spread > .18) {
                double side = (offset / cadence & 1) == 0 ? 1 : -1;
                var mist = center.add(tangent.scale(side * 2.1 * spread)).add(0, .29, 0);
                var flow = closing ? center.add(0, .8, 0).subtract(mist) : tangent.scale(side).add(0, .09, 0);
                burst(mc.level, CombatBursts.Cue.GATEWAY_MIST, scene, 705, tick, mist, flow);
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

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        var scene = UnknownGatewayPacket.client(mc.level);
        CinematicLights.tick(mc);
        GatewayVfx.reconcile(scene);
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
                alpha << 24 | 0xf0dcff);
        pose.popPose();
        gui.drawCenteredString(mc.font, Component.translatable("cinematic.shenronvoid.gateway.subtitle"), center,
                top+16, alpha << 24 | 0xc989ff);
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
        double strength = ease(time, -1, 3)*(1-ease(time, 3, 39))*(1-ease(distance, 8, 72))
                * CovenantClientConfig.GATEWAY_SHAKE.get() * mc.options.screenEffectScale().get();
        event.setPitch(event.getPitch() + (float)(2.1*strength*Math.sin(age*.71)));
        event.setRoll(event.getRoll() + (float)(1.5*strength*Math.cos(age*.51)));
    }
}
