package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.particle.AbyssSlashParticle;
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
        for (var ray : packet.rays()) {
            if (ray.finished() && ray.from() == ray.to()) continue;
            var heading = RadialSlashPacket.heading(packet.offset(), ray.slot());
            AbyssSlashParticle.emitSnapshot(level, packet.origin().add(heading.scale(ray.to())), heading, .86F, 0);
        }
    }
}
