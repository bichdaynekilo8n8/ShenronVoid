package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.Phase3BeamPacket;
import com.bich.shenron.entity.ShenronBossEntity;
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
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.combat.Phase3BeamPacket.*;

/** Presents server receipts even when the caster is outside the camera frustum. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronPhase3BeamRenderer {
    private static final Map<Integer, Frame> FRAMES = new HashMap<>();
    private static ClientLevel level;

    private record Frame(Phase3BeamPacket packet, long received, long offset, AABB bounds) {
        boolean expired(double elapsed) {
            return packet.firing() ? elapsed >= 4 : elapsed >= 9;
        }
        double elapsed(double now) {
            return Math.max(0, now - received - Math.max(0, temporalOffset(packet.caster()) - offset));
        }
    }

    private ShenronPhase3BeamRenderer() {}

    @SubscribeEvent
    public static void receive(Phase3BeamPacket.Received event) {
        var current = Minecraft.getInstance().level;
        reset(current);
        var packet = event.packet;
        if (current == null || !current.dimension().location().equals(packet.dimension())) return;
        var previous = FRAMES.get(packet.caster());
        long castKey = (long) packet.caster() << 32 | Integer.toUnsignedLong(packet.cast());
        if (packet.remaining() == CANCELLED) {
            if (previous == null || previous.packet().cast() == packet.cast()) {
                // A damage callback can cancel synchronously, before its pulse leaves the server.
                FRAMES.put(packet.caster(), new Frame(packet, current.getGameTime(), 0, null));
            }
            return;
        }
        if (previous != null && previous.packet().cast() == packet.cast()
                && previous.packet().remaining() <= packet.remaining()) return;
        FRAMES.put(packet.caster(), new Frame(packet, current.getGameTime(), temporalOffset(packet.caster()),
                new AABB(packet.origin(), packet.end()).inflate(2.4)));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        FRAMES.values().removeIf(frame -> frame.expired(frame.elapsed(now))
                || level.getEntity(frame.packet().caster()) instanceof ShenronBossEntity boss && !boss.isAlive());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() == level) FRAMES.remove(event.getEntity().getId());
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        FRAMES.clear();
        level = current;
    }

    private static long temporalOffset(int caster) {
        return level.getEntity(caster) instanceof ShenronBossEntity boss ? boss.temporalOffset() : 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var batch = CinematicMaterials.SHEETS;
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        try {
            for (Frame sample : FRAMES.values()) {
                if (sample.bounds() == null || sample.bounds().distanceToSqr(camera) > VIEW_RADIUS * VIEW_RADIUS
                        || !event.getFrustum().isVisible(sample.bounds())) continue;
                double elapsed = sample.elapsed(now);
                if (sample.expired(elapsed)) continue;
                var shot = sample.packet();
                Vec3 origin = shot.origin();
                Vec3 direction = shot.end().subtract(origin);
                double length = direction.length();
                if (length <= 0.001 || !Double.isFinite(length)) continue;
                double age = DURATION - shot.remaining() + elapsed;
                double fade = Math.clamp((shot.remaining() - elapsed) / 3, 0, 1);
                pose.pushPose();
                try {
                    pose.translate(origin.x, origin.y, origin.z);
                    Phase3BeamMesh.visualBeam(pose, Phase3BeamMesh.Basis.from(direction.normalize()),
                            shot.firing() ? length : Math.min(length, .75), RADIUS, age,
                            CinematicMaterials.reduced() ? 8 : 12, (float) fade, 0x9f859c, 0xeee1c6);
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            pose.popPose();
            batch.endBatch();
        }
    }
}
