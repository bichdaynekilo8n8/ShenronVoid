package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.GiantArrowPacket;
import com.bich.shenron.combat.GiantArrowPacket.Cue;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;


/** One textured mesh and one effects batch, with no client projectile entities. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class GiantArrowRenderer {
    private static final int LIMIT = 48, AIM_LIMIT = 16;
    private static final double VIEW = GiantArrowPacket.VIEW * GiantArrowPacket.VIEW;
    private static final double COLLAPSE = 1.3, BURST = 17;
    private static final LinkedHashMap<Key, Sample> ARROWS = new LinkedHashMap<>();
    private static final LinkedHashMap<Integer, Sample> AIM = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Key(int owner, int id) {}
    private record Sample(GiantArrowPacket segment, long received, AABB bounds, double arrival) {}

    private GiantArrowRenderer() {}

    @SubscribeEvent
    public static void receive(GiantArrowPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        var packet = event.packet;
        AIM.remove(packet.owner());
        if (packet.cue() == Cue.CLEAR) {
            ARROWS.keySet().removeIf(key -> key.owner() == packet.owner());
            return;
        }
        long now = level.getGameTime();
        if (packet.cue() == Cue.AIM) {
            if (AIM.size() >= AIM_LIMIT) AIM.pollFirstEntry();
            AIM.put(packet.owner(), new Sample(packet, now, new AABB(packet.from(), packet.to()).inflate(.72), 0));
            return;
        }
        Key key = new Key(packet.owner(), packet.id());
        var old = ARROWS.get(key);
        if (old != null && (old.segment().cue() != Cue.FLIGHT || old.segment().travel() > packet.travel())) return;
        if (old == null && ARROWS.size() >= LIMIT) ARROWS.pollFirstEntry();
        AABB bounds = new AABB(packet.from(), packet.to())
                .expandTowards(packet.heading().scale(-Math.min(16, packet.travel() + 6.3)))
                .inflate(packet.cue() == Cue.IMPACT ? 4 : 1.2);
        ARROWS.put(key, new Sample(packet, now, bounds, packet.from().distanceToSqr(packet.to()) > 1.0e-8 ? 1 : 0));
        if (packet.cue() == Cue.IMPACT) {
            Vec3 at = packet.to();
            level.addParticle(com.bich.shenron.registry.ModParticles.ABYSS_SHARD.get(), at.x, at.y, at.z, 0, 0, 0);
        }
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        level = current;
        ARROWS.clear();
        AIM.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        AIM.values().removeIf(sample -> now - sample.received() > 4);
        ARROWS.values().removeIf(sample -> now - sample.received() > switch (sample.segment().cue()) {
            case IMPACT -> 20;
            case END -> 3;
            default -> 12;
        });
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        for (var sample : AIM.values()) {
            if (!event.getFrustum().isVisible(sample.bounds())) continue;
            var arrow = sample.segment();
            ShenronVfxGeometry.line(out, pose, arrow.from().subtract(camera), arrow.to().subtract(camera),
                    .035, 0x61DDD0F9);
        }
        for (var sample : ARROWS.values()) {
            if (sample.bounds().distanceToSqr(camera) > VIEW || !event.getFrustum().isVisible(sample.bounds())) continue;
            var arrow = sample.segment();
            double age = Math.max(0, now - sample.received());
            double opacity = arrow.cue() == Cue.FLIGHT ? 1 : 1 - Math.clamp((age - sample.arrival()) / COLLAPSE, 0, 1);
            Vec3 tip = arrow.from().lerp(arrow.to(), Math.min(1, age));
            double length = Math.min(7.5, arrow.travel() + tip.distanceTo(arrow.from()));
            if (opacity > 0 && length > .025) {
                ShenronVfxGeometry.line(out, pose, tip.subtract(arrow.heading().scale(length)).subtract(camera),
                        tip.subtract(camera), .18, ShenronVfxGeometry.color(opacity, 0xDDD0F9));
            }
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }
}
