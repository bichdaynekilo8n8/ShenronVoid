package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.BlackHoleVisualPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;


import static com.bich.shenron.combat.BlackHoleVisualPacket.*;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronBlackHoleRenderer {
    private static final Map<UUID, Scene> SCENES = new HashMap<>();
    private static final int SHOCK_TICKS = 17;
    private static final double SHAKE_RADIUS = 28;
    private static ClientLevel level;

    private record Scene(BlackHoleVisualPacket packet, long received, AABB bounds, double seed) {
        boolean detonated() {
            return packet.remaining() == DETONATED;
        }

        double left(double elapsed) {
            return Math.max(0, packet.remaining() - elapsed * packet.rate());
        }
    }

    private ShenronBlackHoleRenderer() {}

    @SubscribeEvent
    public static void receive(BlackHoleVisualPacket.Received event) {
        ClientLevel current = Minecraft.getInstance().level;
        resetLevel(current);
        var packet = event.packet;
        if (current == null || !current.dimension().location().equals(packet.dimension())) return;
        if (packet.remaining() == CANCELLED) {
            SCENES.remove(packet.id());
            return;
        }
        if (packet.remaining() == DETONATED) {
            var at = packet.center();
            current.addParticle(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 0, 0, 0);
        }
        double spread = packet.remaining() == DETONATED ? BLACK_HOLE_BLAST_RADIUS + 0.5 : BLACK_HOLE_PULL_RADIUS;
        double seed = (packet.id().getLeastSignificantBits() & 0xffffL) * (Math.TAU / 65536);
        SCENES.put(packet.id(), new Scene(packet, current.getGameTime(),
                new AABB(packet.center(), packet.center()).inflate(spread), seed));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        resetLevel(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        SCENES.values().removeIf(scene -> now - scene.received() >= (scene.detonated() ? SHOCK_TICKS : 3 * SYNC_INTERVAL));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetLevel(null);
    }

    private static void resetLevel(ClientLevel current) {
        if (level == current) return;
        SCENES.clear();
        level = current;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        Vec3 eye = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        for (Scene scene : SCENES.values()) {
            if (scene.detonated() || !event.getFrustum().isVisible(scene.bounds())) continue;
            Vec3 at = scene.packet().center().subtract(eye);
            pose.pushPose();
            try {
                pose.translate(at.x, at.y, at.z);
                ShenronVfxGeometry.ring(out, pose, BLACK_HOLE_PULL_RADIUS, .04, 64, scene.seed(), 0x487E60A7);
            } finally {
                pose.popPose();
            }
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }


}
