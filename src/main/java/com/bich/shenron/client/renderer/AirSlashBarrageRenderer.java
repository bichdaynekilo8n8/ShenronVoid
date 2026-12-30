package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AirSlashBarragePacket;
import com.bich.shenron.combat.AirSlashBarrageProfile;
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
        var owner = CombatVfxReceipts.owner(level, packet.owner());
        long now = level.getGameTime();
        for (var blade : packet.blades()) {
            if (!SharedVfx.finite(blade.heading()) || !SharedVfx.finite(blade.to())) continue;
            var key = CombatVfxReceipts.key("shenron/flight_blade", owner, blade.id(), 0);
            if (!blade.terminal()) {
                CombatVfxReceipts.sustain(level, key, new VfxAttachment.World(blade.to()),
                        blade.to().add(blade.heading()), AirSlashBarrageProfile.scale(blade.slot()), 0xaee7ff, .92, false);
            } else CombatVfxReceipts.stop(level, key);
            int contactIndex = 0;
            for (var contact : blade.contacts()) {
                var normal = contact.face() == null ? blade.heading().reverse() : net.minecraft.world.phys.Vec3.atLowerCornerOf(contact.face().getNormal());
                CombatVfxReceipts.play(level, "shared/energy_impact", owner, blade.id() ^ Long.rotateLeft(now, 20),
                        contactIndex++, now, 12, contact.at(), contact.at().add(normal), .58, 0xb8eaff, 1);
            }
        }
    }
}
