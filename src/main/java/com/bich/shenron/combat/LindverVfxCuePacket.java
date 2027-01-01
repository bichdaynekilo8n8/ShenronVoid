package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** Server-confirmed presentation events without an existing visual snapshot. */
public record LindverVfxCuePacket(ResourceLocation dimension, UUID actor, int entityId, Cue cue,
                                  long tick, long cast, int value, Vec3 point, Vec3 axis)
        implements CustomPacketPayload {
    public enum Cue {
        MELEE_RELEASE, MELEE_CONTACT, STORM_RELEASE, STORM_CONTACT, STORM_BLOCK, FALLING_CONTACT,
        BLINK, MARK, MARK_END, MARK_BURST, SHADOW_CHARGE, SHADOW_RELEASE, SHADOW_CONTACT
    }

    private static final Type<LindverVfxCuePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_vfx_cue"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverVfxCuePacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension);
                buf.writeUUID(p.actor);
                buf.writeVarInt(p.entityId);
                buf.writeEnum(p.cue);
                buf.writeVarLong(p.tick);
                buf.writeVarLong(p.cast);
                buf.writeVarInt(p.value);
                buf.writeVec3(p.point);
                buf.writeVec3(p.axis);
            }, buf -> new LindverVfxCuePacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    buf.readEnum(Cue.class), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(),
                    buf.readVec3(), buf.readVec3()));

    public static void emit(ServerLevel level, Entity actor, Cue cue, long cast, int value, Vec3 point, Vec3 axis) {
        var packet = new LindverVfxCuePacket(level.dimension().location(), actor.getUUID(), actor.getId(),
                cue, level.getGameTime(), cast, value, point, axis);
        PacketDistributor.sendToPlayersNear(level, null, point.x, point.y, point.z, 80, packet);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_vfx_cue_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    @Override public Type<LindverVfxCuePacket> type() { return TYPE; }

    public static final class Received extends Event {
        public final LindverVfxCuePacket packet;
        private Received(LindverVfxCuePacket packet) { this.packet = packet; }
    }
}
