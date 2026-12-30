package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.Phase3BeamPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.combat.Phase3BeamPacket.*;

/** Presents server receipts even when the caster is outside the camera frustum. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronPhase3BeamRenderer {
    private static final Map<Integer, Frame> FRAMES = new HashMap<>();
    private static ClientLevel level;

    private record Frame(Phase3BeamPacket packet, long received, long offset, AABB bounds, java.util.UUID owner) {
        boolean expired(double elapsed) {
            return packet.firing() ? elapsed >= 4 : elapsed >= 9;
        }
        double elapsed(double now) {
            return Math.max(0, now - received - Math.max(0, temporalOffset(packet.caster()) - offset));
        }
    }

    private ShenronPhase3BeamRenderer() {}

    @SubscribeEvent
    public static void receive(Phase3BeamPacket.Received event) {
        var current = Minecraft.getInstance().level;
        reset(current);
        var packet = event.packet;
        if (current == null || !current.dimension().location().equals(packet.dimension())) return;
        var previous = FRAMES.get(packet.caster());
        var owner = CombatVfxReceipts.owner(current, packet.caster());
        if (packet.remaining() == CANCELLED) {
            if (previous == null || previous.packet().cast() == packet.cast()) {
                // A damage callback can cancel synchronously, before its pulse leaves the server.
                if (previous != null) stop(previous);
                FRAMES.put(packet.caster(), new Frame(packet, current.getGameTime(), 0, null, owner));
            }
            return;
        }
        if (previous != null && previous.packet().cast() == packet.cast()
                && previous.packet().remaining() <= packet.remaining()) return;
        FRAMES.put(packet.caster(), new Frame(packet, current.getGameTime(), temporalOffset(packet.caster()),
                new AABB(packet.origin(), packet.end()).inflate(2.4), owner));
        if (previous != null && previous.packet().cast() != packet.cast()) stop(previous);
        Vec3 contact = packet.firstTarget() != null ? packet.firstTarget() : packet.wall() != null ? packet.end() : null;
        if (packet.firing() && contact != null && packet.remaining() % 3 == 0)
            CombatVfxReceipts.play(level, "shared/energy_impact", owner, packet.cast(), packet.remaining(),
                    current.getGameTime(), 8, contact, null, RADIUS, 0xd4b6ff, .8);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        FRAMES.values().removeIf(frame -> {
            var shot = frame.packet();
            if (frame.expired(frame.elapsed(now))
                    || level.getEntity(shot.caster()) instanceof ShenronBossEntity boss && !boss.isAlive()) {
                stop(frame);
                return true;
            }
            if (shot.remaining() == CANCELLED) return false;
            var charge = CombatVfxReceipts.key("shared/plasma_core", frame.owner(), shot.cast(), 0);
            var origin = new VfxAttachment.World(shot.origin());
            var caster = level.getEntity(shot.caster());
            if (shot.firing()) {
                CombatVfxReceipts.sustain(level, CombatVfxReceipts.key("shared/energy_beam", frame.owner(), shot.cast(), 0),
                        origin, shot.end(), RADIUS, 0xd9b4ff, 1.1, false);
            } else {
                VfxAttachment socket = caster instanceof ShenronBossEntity boss
                        ? VfxAttachment.castingSocket(boss, com.bich.shenron.combat.CastingSockets.Socket.CHEST, Vec3.ZERO)
                        : origin;
                CombatVfxReceipts.sustain(level, charge, socket, null, RADIUS * 1.6, 0xc39cff, .82, false);
            }
            return false;
        });
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() != level) return;
        var removed = FRAMES.remove(event.getEntity().getId());
        if (removed != null) stop(removed);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        FRAMES.clear();
        level = current;
    }

    private static long temporalOffset(int caster) {
        return level.getEntity(caster) instanceof ShenronBossEntity boss ? boss.temporalOffset() : 0;
    }

    private static void stop(Frame frame) {
        if (level == null || frame.packet().remaining() == CANCELLED) return;
        for (String preset : java.util.List.of("shared/plasma_core", "shared/energy_beam"))
            CombatVfxReceipts.stop(level, CombatVfxReceipts.key(preset, frame.owner(), frame.packet().cast(), 0));
    }
}
