package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.particle.AbyssSlashParticle;
import com.bich.shenron.combat.AirSlashBarragePacket;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AirSlashBarrageRenderer {
    private AirSlashBarrageRenderer() {}

    @SubscribeEvent
    public static void receive(AirSlashBarragePacket.Received event) {
        var level = Minecraft.getInstance().level;
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension()) || packet.clear()) return;
        for (var blade : packet.blades()) {
            if (!blade.terminal() || !blade.from().equals(blade.to())) {
                AbyssSlashParticle.emitSnapshot(level, blade.to(), blade.heading(),
                        (float) com.bich.shenron.combat.AirSlashBarrageProfile.scale(blade.slot()), 0);
            }
        }
    }
}
