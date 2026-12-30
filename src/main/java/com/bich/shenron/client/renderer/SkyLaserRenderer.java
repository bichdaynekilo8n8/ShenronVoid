package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.SkyLaserPacket;
import com.bich.shenron.combat.SkyLaserPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;
import java.util.UUID;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class SkyLaserRenderer {
    private record Key(int caster, long cast, int slot) {}
    private record Strike(SkyLaserPacket packet, UUID owner, long received) {}
    private static final LinkedHashMap<Key, Strike> STRIKES = new LinkedHashMap<>();
    private static ClientLevel level;

    private SkyLaserRenderer() {}

    @SubscribeEvent
    public static void receive(SkyLaserPacket.Received event) {
        reset();
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension())
                || !Float.isFinite(packet.halfWidth()) || packet.halfWidth() <= 0
                || !SharedVfx.finite(packet.column().source()) || !SharedVfx.finite(packet.column().end())) return;
        var key = new Key(packet.caster(), packet.cast(), packet.slot());
        var old = STRIKES.get(key);
        if (old != null && old.packet().stage() != Stage.WARNING) return;
        var owner = old == null ? CombatVfxReceipts.owner(level, packet.caster()) : old.owner();
        if (STRIKES.size() >= 160 && old == null) STRIKES.pollFirstEntry();
        STRIKES.put(key, new Strike(packet, owner, level.getGameTime()));
        if (packet.stage() != Stage.WARNING) stopWarning(level, owner, packet.cast(), packet.slot());
        if (packet.stage() == Stage.IMPACT)
            impact(level, owner, packet.cast(), packet.slot(), packet.impactAt(),
                    packet.column().source(), packet.column().end(), packet.halfWidth());
    }

    static void warning(ClientLevel world, UUID owner, long cast, int slot, Vec3 end, double radius) {
        var key = CombatVfxReceipts.key("shared/ground_decal", owner, cast, slot);
        CombatVfxReceipts.sustain(world, key, new VfxAttachment.World(end.add(0, .05, 0)), null,
                radius, radius >= 2 ? 0xffdb94 : 0xbd87ff, .86, false);
    }

    static void stopWarning(ClientLevel world, UUID owner, long cast, int slot) {
        CombatVfxReceipts.stop(world, CombatVfxReceipts.key("shared/ground_decal", owner, cast, slot));
    }

    static void impact(ClientLevel world, UUID owner, long cast, int slot, long started, Vec3 source, Vec3 end, double radius) {
        if (world.getGameTime() - started >= 10 || started > world.getGameTime() + 2) return;
        int tint = radius >= 2 ? 0xffe4ab : 0xd1abff;
        CombatVfxReceipts.play(world, "shared/energy_beam", owner, cast, slot, started, 9,
                source, end, radius, tint, 1.1);
        CombatVfxReceipts.play(world, "shared/energy_impact", owner, cast, slot, started, 14,
                end.add(0, .05, 0), null, radius, tint, .95);
        if (slot % 4 == 0)
            CombatVfxReceipts.play(world, "shared/dimensional_rift", owner, cast, slot, started, 14,
                    source, null, radius * .76, tint, .68);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset();
        if (level == null || Minecraft.getInstance().isPaused()) return;
        long now = level.getGameTime();
        STRIKES.values().removeIf(strike -> {
            var packet = strike.packet();
            if (packet.stage() != Stage.WARNING) return now - strike.received() > 30;
            var actor = level.getEntity(packet.caster());
            if (actor == null || !actor.isAlive() || now - strike.received() > 160 || now > packet.impactAt() + 2) {
                stopWarning(level, strike.owner(), packet.cast(), packet.slot());
                return true;
            }
            warning(level, strike.owner(), packet.cast(), packet.slot(), packet.column().end(), packet.halfWidth());
            return false;
        });
    }

    private static void reset() {
        var current = Minecraft.getInstance().level;
        if (level == current) return;
        STRIKES.clear();
        level = current;
    }
}
