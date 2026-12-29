package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.SkyLaserPacket;
import com.bich.shenron.combat.SkyLaserPacket.Stage;
import com.bich.shenron.registry.ModParticles;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class SkyLaserRenderer {
    private record Key(int caster, long cast, int slot) {}
    private record Strike(SkyLaserPacket packet, long received) {}
    private static final LinkedHashMap<Key, Strike> STRIKES = new LinkedHashMap<>();
    private static ClientLevel level;

    private SkyLaserRenderer() {}

    @SubscribeEvent
    public static void receive(SkyLaserPacket.Received event) {
        reset();
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension())
                || !Float.isFinite(packet.halfWidth()) || packet.halfWidth() <= 0) return;
        var key = new Key(packet.caster(), packet.cast(), packet.slot());
        var old = STRIKES.get(key);
        if (old != null && old.packet().stage() != Stage.WARNING) return;
        if (old == null && STRIKES.size() >= 128) STRIKES.pollFirstEntry();
        STRIKES.put(key, new Strike(packet, level.getGameTime()));
        if (packet.stage() != Stage.IMPACT) return;
        var column = packet.column();
        emitBeam(level, column.source(), column.end());
    }

    static void emitWarning(ClientLevel world, Vec3 at) {
        world.addParticle(ModParticles.SKY_LASER_SPARK.get(), at.x, at.y + .1, at.z, 0, .07, 0);
    }

    static void emitBeam(ClientLevel world, Vec3 source, Vec3 end) {
        double length = source.distanceTo(end);
        if (!Double.isFinite(length)) return;
        int steps = Math.clamp((int) Math.ceil(length), 1, 80);
        for (int i = 0; i <= steps; ++i) {
            var at = source.lerp(end, i / (double) steps);
            world.addParticle(ModParticles.SKY_LASER_BEAM.get(), at.x, at.y, at.z, 0, 0, 0);
        }
        world.addParticle(ModParticles.SKY_LASER_IMPACT.get(), end.x, end.y, end.z, 0, 0, 0);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset();
        if (level == null) return;
        long now = level.getGameTime();
        STRIKES.values().removeIf(strike -> {
            var packet = strike.packet();
            if (packet.stage() != Stage.WARNING) return now - strike.received() > 20;
            var actor = level.getEntity(packet.caster());
            if (actor == null || !actor.isAlive() || now - strike.received() > 160) return true;
            if (now > packet.impactAt() + 30) return true;
            if ((now + packet.slot()) % 4 == 0) emitWarning(level, packet.column().end());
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
