package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AreaCurseRules;
import com.bich.shenron.combat.AreaCurseVisualPacket;
import com.bich.shenron.particle.AreaCurseOptions;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AreaCurseRenderer {
    private record Charge(Particle particle, int owner, long updated) {}
    private static final Map<UUID, Charge> CHARGES = new HashMap<>();
    private static ClientLevel level;

    private AreaCurseRenderer() {}

    @SubscribeEvent
    public static void receive(AreaCurseVisualPacket.Received event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        var cue = event.packet;
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        var at = cue.center();
        var charge = CHARGES.get(cue.cast());
        if (cue.step() == AreaCurseVisualPacket.CANCELLED || cue.step() == AreaCurseVisualPacket.IMPACT) {
            CHARGES.remove(cue.cast());
            if (charge != null) charge.particle().remove();
            if (cue.step() == AreaCurseVisualPacket.CANCELLED) return;
            level.addParticle(new AreaCurseOptions(cue.owner(), 1, (float) AreaCurseRules.HALF_WIDTH),
                    at.x, at.y, at.z, 0, 0, 0);
        } else {
            var particle = charge == null || !charge.particle().isAlive()
                    ? mc.particleEngine.createParticle(new AreaCurseOptions(cue.owner(), 0,
                            (float) AreaCurseRules.HALF_WIDTH), at.x, at.y, at.z, 0, 0, 0)
                    : charge.particle();
            if (particle != null) CHARGES.put(cue.cast(), new Charge(particle, cue.owner(), level.getGameTime()));
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        CHARGES.values().removeIf(charge -> {
            var owner = level.getEntity(charge.owner());
            if (owner != null && owner.isAlive() && charge.particle().isAlive()
                    && level.getGameTime() - charge.updated() < 14) return false;
            charge.particle().remove();
            return true;
        });
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        CHARGES.values().forEach(charge -> charge.particle().remove());
        CHARGES.clear();
        level = current;
    }
}
