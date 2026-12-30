package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AreaCurseRules;
import com.bich.shenron.combat.AreaCurseVisualPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.LinkedHashMap;
import java.util.UUID;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AreaCurseRenderer {
    private record Receipt(UUID owner, int step) {}
    private static final LinkedHashMap<UUID, Receipt> CASTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private AreaCurseRenderer() {}

    @SubscribeEvent
    public static void receive(AreaCurseVisualPacket.Received event) {
        var world = Minecraft.getInstance().level;
        if (world != level) {
            CASTS.clear();
            level = world;
        }
        var cue = event.packet;
        if (world == null || !world.dimension().location().equals(cue.dimension()) || !SharedVfx.finite(cue.center())) return;
        var old = CASTS.get(cue.cast());
        if (old != null && (old.step() == AreaCurseVisualPacket.CANCELLED || old.step() >= cue.step()
                && cue.step() != AreaCurseVisualPacket.CANCELLED)) return;
        var owner = old == null ? CombatVfxReceipts.owner(world, cue.owner()) : old.owner();
        if (old == null && CASTS.size() >= 96) CASTS.pollFirstEntry();
        CASTS.put(cue.cast(), new Receipt(owner, cue.step()));
        long cast = cue.cast().getMostSignificantBits() ^ cue.cast().getLeastSignificantBits();
        long now = world.getGameTime();
        var at = cue.center().add(0, .05, 0);
        var mark = CombatVfxReceipts.key("shared/ground_decal", owner, cast, 0);
        if (cue.step() == AreaCurseVisualPacket.CANCELLED || cue.step() == AreaCurseVisualPacket.IMPACT) {
            CombatVfxReceipts.stop(world, mark);
            if (cue.step() == AreaCurseVisualPacket.IMPACT)
                CombatVfxReceipts.play(world, "shared/soft_fog", owner, cast, 1, now,
                        20, at, null, AreaCurseRules.HALF_WIDTH, 0xae478e, .78);
        } else {
            CombatVfxReceipts.play(world, mark, now, Math.max(1, AreaCurseVisualPacket.IMPACT - cue.step()),
                    at, null, AreaCurseRules.HALF_WIDTH, 0xc477b4, .8, false);
        }
    }
}
