package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.WardenSummonVisualPacket;
import com.bich.shenron.particle.VoidTeleportOptions;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class WardenSummonRenderer {
    private static final LinkedHashMap<UUID, WardenSummonVisualPacket> CUES = new LinkedHashMap<>();
    private static ClientLevel level;

    private WardenSummonRenderer() {}

    @SubscribeEvent
    public static void receive(WardenSummonVisualPacket.Received event) {
        reset();
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension())
                || level.getGameTime() >= cue.tick() + cue.stage().lifetime) return;
        var last = CUES.get(cue.warden());
        if (last != null && last.stage().ordinal() >= cue.stage().ordinal()) return;
        if (last == null && CUES.size() >= 48) CUES.pollFirstEntry();
        CUES.put(cue.warden(), cue);
        var at = cue.feet();
        int style = switch (cue.stage()) {
            case OPEN -> VoidTeleportOptions.ARRIVAL_RING;
            case SEAL -> VoidTeleportOptions.DEPARTURE;
            case DISSOLVE -> VoidTeleportOptions.AFTERIMAGE;
        };
        level.addParticle(new VoidTeleportOptions(style, .9F, 2.9F), at.x, at.y, at.z, 0, 0, 0);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset();
        if (level != null) CUES.values().removeIf(cue -> level.getGameTime() >= cue.tick() + cue.stage().lifetime);
    }

    private static void reset() {
        var current = Minecraft.getInstance().level;
        if (level == current) return;
        CUES.clear();
        level = current;
    }
}
