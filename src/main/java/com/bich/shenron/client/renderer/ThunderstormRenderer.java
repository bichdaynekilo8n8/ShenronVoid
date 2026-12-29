package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronPhase5Thunderstorm;
import com.bich.shenron.combat.ThunderstormVisualPacket;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;


import static com.bich.shenron.combat.ThunderstormVisualPacket.*;

/** Skill 24's local meshes. The server determines the warning footprint and when the bolt exists. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ThunderstormRenderer {
    private static final int VIOLET = 0x7840dd, LILAC = 0xc69aff, WHITE = 0xfff2ff;
    private static final ResourceLocation CLOUD_MAP = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/particle/thunderstorm_cloud.png");
    private static final RenderType CLOUD = CinematicRenderPipeline.mesh("shenron_thundercloud", CLOUD_MAP,
            VertexFormat.Mode.QUADS, true, false);
    private static final RenderType MIST = CinematicRenderPipeline.mesh("shenron_thundercloud_mist",
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/particle/abyss_mist_0.png"),
            VertexFormat.Mode.QUADS, true, false);
    private static final int MAX_EFFECTS = 128;
    private static final int MAX_DRAWN = 24;
    private static final LinkedHashMap<ThunderstormVisualPacket.Key, Effect> EFFECTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Effect(ThunderstormVisualPacket packet, AABB bounds) {}

    private ThunderstormRenderer() {}

    @SubscribeEvent
    public static void receive(ThunderstormVisualPacket.Received event) {
        reset();
        if (level == null) return;
        ThunderstormVisualPacket packet = event.packet;
        if (packet.stage() == Stage.CANCEL) {
            EFFECTS.values().removeIf(effect -> effect.packet.owner() == packet.owner()
                    && effect.packet.cast() == packet.cast() && effect.packet.stage() != Stage.IMPACT);
            return;
        }
        Effect previous = EFFECTS.get(packet.key());
        if (previous != null && previous.packet.stage().ordinal() >= packet.stage().ordinal()) return;
        if (packet.end() <= level.getGameTime()) return;
        Vec3 point = packet.point();
        double height = packet.stage() == Stage.CHARGE ? 2 : STRIKE_HEIGHT + 4;
        AABB bounds = new AABB(point.add(-6, -3, -6), point.add(6, height, 6));
        if (previous == null && EFFECTS.size() >= MAX_EFFECTS) EFFECTS.pollFirstEntry();
        EFFECTS.put(packet.key(), new Effect(packet, bounds));
    }

    private static void reset() {
        ClientLevel current = Minecraft.getInstance().level;
        if (level != current) {
            EFFECTS.clear();
            level = current;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset();
        if (level != null) EFFECTS.values().removeIf(effect -> level.getGameTime() >= effect.packet.end());
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var eye = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        for (Effect effect : EFFECTS.values()) {
            if (!event.getFrustum().isVisible(effect.bounds())) continue;
            var packet = effect.packet();
            float fade = ShenronVisualBudget.envelope(now - packet.start(), packet.end() - packet.start(), 1, 5);
            if (fade <= 0 || packet.stage() == Stage.CHARGE) continue;
            Vec3 point = packet.point().subtract(eye).add(0, .04, 0);
            pose.pushPose();
            try {
                pose.translate(point.x, point.y, point.z);
                if (packet.stage() == Stage.WARNING) {
                    ShenronVfxGeometry.ring(out, pose, ShenronPhase5Thunderstorm.HIT_RADIUS,
                            .04, 24, 0, ShenronVfxGeometry.color(fade * .6, 0xC69AFF));
                } else if (packet.stage() == Stage.IMPACT) {
                    ShenronVfxGeometry.bolt(out, pose, new Vec3(0, STRIKE_HEIGHT, 0), Vec3.ZERO,
                            packet.cast() ^ packet.strike(), .12, ShenronVfxGeometry.color(fade, 0xFFF2FF));
                }
            } finally {
                pose.popPose();
            }
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }
}
