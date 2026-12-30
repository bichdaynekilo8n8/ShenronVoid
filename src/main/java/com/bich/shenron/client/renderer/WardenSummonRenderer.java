package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.WardenSummonVisualPacket;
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
        String preset = switch (cue.stage()) {
            case OPEN -> "guardian/warden_sculk";
            case SEAL -> "guardian/warden_soul";
            case DISSOLVE -> "shared/noise_dissolve";
        };
        CombatVfxReceipts.play(level, preset, cue.warden(), cue.tick(), cue.stage().ordinal(), cue.tick(),
                cue.stage().lifetime, at, null, 1.45, 0x77e0d2, .92);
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
