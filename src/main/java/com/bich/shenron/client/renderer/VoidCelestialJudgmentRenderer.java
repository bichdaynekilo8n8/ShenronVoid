package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.VoidCelestialJudgmentPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.combat.VoidCelestialJudgment.END;
import static com.bich.shenron.combat.VoidCelestialJudgment.TELEGRAPH;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class VoidCelestialJudgmentRenderer {
    private record Scene(VoidCelestialJudgmentPacket packet, BitSet seenStrikes) {}
    private static final Map<UUID, Scene> SCENES = new HashMap<>();
    private static ClientLevel activeLevel;

    private VoidCelestialJudgmentRenderer() { }

    private static ClientLevel level() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != activeLevel) {
            SCENES.clear();
            activeLevel = current;
        }
        return current;
    }

    @SubscribeEvent
    public static void receive(VoidCelestialJudgmentPacket.Received event) {
        var packet = event.packet;
        var level = level();
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        var previous = SCENES.get(packet.owner());
        if (previous != null && previous.packet().start() > packet.start()) return;
        if (packet.columns().isEmpty()) {
            SCENES.remove(packet.owner());
            return;
        }
        BitSet seen = previous != null && previous.packet().start() == packet.start()
                ? previous.seenStrikes() : new BitSet(packet.columns().size());
        SCENES.put(packet.owner(), new Scene(packet, seen));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = level();
        if (level == null) return;
        long now = level.getGameTime();
        SCENES.values().removeIf(scene -> now - scene.packet().start() >= END);
        for (var scene : SCENES.values()) {
            var packet = scene.packet();
            var columns = packet.columns();
            for (int slot = 0; slot < columns.size(); slot++) {
                var column = columns.get(slot);
                if (column.fired()) {
                    long sinceHit = now - column.struckAt();
                    if (sinceHit < 0 || scene.seenStrikes().get(slot)) continue;
                    scene.seenStrikes().set(slot);
                    SkyLaserRenderer.stopWarning(level, packet.owner(), packet.start(), slot);
                    if (sinceHit < 9) SkyLaserRenderer.impact(level, packet.owner(), packet.start(), slot, column.struckAt(),
                            column.source(), column.end(), column.radius());
                } else if (now - packet.start() >= TELEGRAPH && now - packet.start() < column.fireAge()) {
                    SkyLaserRenderer.warning(level, packet.owner(), packet.start(), slot, column.end(), column.radius());
                }
            }
        }
    }

    public static double age(ShenronBossEntity boss, float partial) {
        if (level() == null || boss.level() != activeLevel || boss.getCombatPhase() != 2) return -1;
        var scene = SCENES.get(boss.getUUID());
        return scene == null ? -1 : boss.level().getGameTime() - scene.packet().start() + partial;
    }

}
