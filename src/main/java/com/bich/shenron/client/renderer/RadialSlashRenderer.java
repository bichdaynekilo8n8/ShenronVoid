package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.RadialSlashPacket;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class RadialSlashRenderer {
    private RadialSlashRenderer() {}

    @SubscribeEvent
    public static void receive(RadialSlashPacket.Received event) {
        var level = Minecraft.getInstance().level;
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension()) || packet.clear()) return;
        var owner = CombatVfxReceipts.owner(level, packet.owner());
        long now = level.getGameTime();
        int stride = switch (SharedVfxPreview.quality().canonical()) {
            case LOW -> 8;
            case MEDIUM, BALANCED -> 4;
            case HIGH -> 3;
            case ULTRA, CINEMATIC -> 2;
        };
        for (var ray : packet.rays()) {
            var direction = RadialSlashPacket.heading(packet.offset(), ray.slot());
            var tip = packet.origin().add(direction.scale(ray.to()));
            if (ray.slot() == 0 && ray.from() == 0 && !ray.finished())
                CombatVfxReceipts.play(level, "shared/pulse_shockwave", owner, packet.cast(), 0, now,
                        (int) Math.ceil(RadialSlashPacket.RANGE / RadialSlashPacket.SPEED),
                        packet.origin(), null, RadialSlashPacket.RANGE, 0xcda8ff, .73);
            if (ray.slot() % stride == 0) {
                var key = CombatVfxReceipts.key("shenron/flight_blade", owner, packet.cast(), ray.slot());
                if (!ray.finished()) CombatVfxReceipts.sustain(level, key, new VfxAttachment.World(tip),
                        tip.add(direction), .86, 0xe0c1ff, .9, false);
                else CombatVfxReceipts.stop(level, key);
            }
            int index = 0;
            for (var contact : ray.contacts()) {
                var at = packet.origin().add(direction.scale(contact.along()));
                CombatVfxReceipts.play(level, "shared/energy_impact", owner, packet.cast() ^ Long.rotateLeft(now, 22),
                        ray.slot() * 4 + index++, now, 9, at, null, .58, 0xe6cbff, .77);
            }
        }
    }
}
