package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import javax.annotation.Nullable;

/** One cast-clock snapshot. Contact positions come from the same server pulse that applies damage. */
public record Phase3BeamPacket(ResourceLocation dimension, int caster, int cast, int remaining, int playback,
                               Vec3 origin, Vec3 end, @Nullable Direction wall,
                               @Nullable Vec3 firstTarget) implements CustomPacketPayload {
    public static final int DURATION = 30;
    public static final int FIRE_TICKS = 20;
    public static final int CANCELLED = 0;
    public static final double RADIUS = 0.55D;
    public static final double VIEW_RADIUS = 76D;
    public static final Type<Phase3BeamPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "phase3_beam"));

    public static final StreamCodec<RegistryFriendlyByteBuf, Phase3BeamPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.caster);
                buf.writeVarInt(packet.cast);
                buf.writeByte(packet.remaining);
                if (packet.remaining == CANCELLED) return;
                buf.writeByte(packet.playback);
                buf.writeVec3(packet.origin);
                buf.writeVec3(packet.end);
                buf.writeByte(packet.wall == null ? -1 : packet.wall.get3DDataValue());
                buf.writeBoolean(packet.firstTarget != null);
                if (packet.firstTarget != null) buf.writeVec3(packet.firstTarget);
            },
            buf -> {
                var dimension = buf.readResourceLocation();
                int caster = buf.readVarInt(), cast = buf.readVarInt(), remaining = buf.readUnsignedByte();
                if (remaining == CANCELLED)
                    return new Phase3BeamPacket(dimension, caster, cast, remaining, 1, Vec3.ZERO, Vec3.ZERO, null, null);
                int playback = buf.readUnsignedByte();
                Vec3 origin = buf.readVec3(), end = buf.readVec3();
                int wall = buf.readByte();
                return new Phase3BeamPacket(dimension, caster, cast, remaining, playback, origin, end,
                        wall < 0 ? null : Direction.from3DDataValue(wall), buf.readBoolean() ? buf.readVec3() : null);
            });

    public boolean firing() {
        return remaining > CANCELLED && remaining <= FIRE_TICKS;
    }

    @Override
    public Type<Phase3BeamPacket> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("phase3_beam_2").playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    if (context.player().level().dimension().location().equals(packet.dimension))
                        NeoForge.EVENT_BUS.post(new Received(packet));
                }));
    }

    public static final class Received extends Event {
        public final Phase3BeamPacket packet;

        private Received(Phase3BeamPacket packet) {
            this.packet = packet;
        }
    }
}
