package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.BlackHoleVisualPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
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
            CombatVfxReceipts.stop(current, CombatVfxReceipts.key("shenron/gravity_core", packet.id(), 0, 0));
            return;
        }
        if (packet.remaining() == DETONATED) {
            var at = packet.center();
            CombatVfxReceipts.stop(current, CombatVfxReceipts.key("shenron/gravity_core", packet.id(), 0, 0));
            long now = current.getGameTime();
            CombatVfxReceipts.play(current, "shared/pulse_shockwave", packet.id(), now, 0, now,
                    SHOCK_TICKS, at, null, BLACK_HOLE_BLAST_RADIUS, 0xad78ff, 1.12);
            CombatVfxReceipts.play(current, "shared/energy_impact", packet.id(), now, 1, now,
                    12, at, null, 1.25, 0xf2d4ff, 1);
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
        for (var scene : SCENES.values()) {
            if (scene.detonated()) continue;
            var id = scene.packet().id();
            var center = scene.packet().center();
            double left = scene.left(now - scene.received());
            double compression = Math.clamp(1 - left / 20, 0, 1);
            CombatVfxReceipts.sustain(level, CombatVfxReceipts.key("shenron/gravity_core", id, 0, 0),
                    new VfxAttachment.World(center), null, .92 - .27 * compression, 0x737184, .96, true);
            if ((now & 3) == 0)
                CombatBursts.play(CombatBursts.Cue.BLACK_HOLE, id, now, center, SkillMeshes.UP);
        }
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
        if (!SkillMeshes.frame(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Scene scene : SCENES.values()) {
            if (scene.detonated() || !event.getFrustum().isVisible(scene.bounds())) continue;
            double age = level.getGameTime() + partial - scene.received();
            var point = scene.packet().center();
            SkillMeshes.ground(SkillMeshes.Asset.ACCRETION, scene, point, BLACK_HOLE_PULL_RADIUS,
                    BLACK_HOLE_PULL_RADIUS, .42, age, SkillMeshes.Priority.CUE);

        }
    }


}
