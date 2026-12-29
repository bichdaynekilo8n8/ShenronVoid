package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.VoidStrikePacket;
import com.bich.shenron.particle.VoidSlashSwingOptions;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class VoidStrikeRenderer {
    private VoidStrikeRenderer() {}

    @SubscribeEvent
    public static void receive(VoidStrikePacket.Received event) {
        var level = Minecraft.getInstance().level;
        var cue = event.packet;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        var from = cue.origin();
        level.addParticle(new VoidSlashSwingOptions(cue.size(), cue.yaw(), 0),
                from.x, from.y, from.z, 0, 0, 0);
    }
}
