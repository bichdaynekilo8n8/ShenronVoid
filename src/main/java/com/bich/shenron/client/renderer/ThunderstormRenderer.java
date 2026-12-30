package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronPhase5Thunderstorm;
import com.bich.shenron.combat.ThunderstormVisualPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;


import static com.bich.shenron.combat.ThunderstormVisualPacket.*;

/** Skill 24's local meshes. The server determines the warning footprint and when the bolt exists. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ThunderstormRenderer {
    private static final int MAX_EFFECTS = 128;
    private static final LinkedHashMap<ThunderstormVisualPacket.Key, Effect> EFFECTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Effect(ThunderstormVisualPacket packet) {}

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
        if (previous == null && EFFECTS.size() >= MAX_EFFECTS) EFFECTS.pollFirstEntry();
        EFFECTS.put(packet.key(), new Effect(packet));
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
        if (level == null || Minecraft.getInstance().isPaused()) return;
        long now = level.getGameTime();
        EFFECTS.values().removeIf(effect -> now >= effect.packet.end());
        for (var effect : EFFECTS.values()) {
            var packet = effect.packet();
            var owner = CombatVfxReceipts.owner(level, packet.owner());
            var point = packet.point().add(0, .05, 0);
            double radius = ShenronPhase5Thunderstorm.HIT_RADIUS;
            float gain = ShenronVisualBudget.envelope(now - packet.start(), packet.end() - packet.start(), 1, 5);
            switch (packet.stage()) {
                case CHARGE -> CombatVfxReceipts.sustain(level,
                        CombatVfxReceipts.key("shared/soft_fog", owner, packet.cast(), 0),
                        new VfxAttachment.World(point.add(0, STRIKE_HEIGHT, 0)), null, 4.2, 0x9383d1, .72 * gain, false);
                case WARNING -> SkyLaserRenderer.warning(level, owner, packet.cast(), packet.strike(), point, radius);
                case IMPACT -> {
                    SkyLaserRenderer.stopWarning(level, owner, packet.cast(), packet.strike());
                    CombatVfxReceipts.play(level, "shared/arc_lightning", owner, packet.cast(), packet.strike(),
                            packet.start(), (int) (packet.end() - packet.start()), point.add(0, STRIKE_HEIGHT, 0),
                            point, .58, 0xc4c0ff, 1.1);
                    CombatVfxReceipts.play(level, "shared/energy_impact", owner, packet.cast(), packet.strike(),
                            packet.start(), (int) (packet.end() - packet.start()), point, null, radius, 0xdcb9ff, .86);
                }
                default -> {}
            }
        }
    }

}
