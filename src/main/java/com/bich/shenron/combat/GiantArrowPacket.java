package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Giant Arrow's checked tip path and terminal contact, in world coordinates. */
public record GiantArrowPacket(ResourceLocation dimension, int owner, int id, Cue cue,
                               Vec3 from, Vec3 to, Vec3 heading, float travel, Direction face)
        implements CustomPacketPayload {
    public enum Cue { AIM, FLIGHT, IMPACT, END, CLEAR }

    public static final int VIEW = 96;
    private static final Type<GiantArrowPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "giant_arrow"));
    private static final StreamCodec<RegistryFriendlyByteBuf, GiantArrowPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.owner);
                buf.writeVarInt(packet.id);
                buf.writeEnum(packet.cue);
                if (packet.cue == Cue.CLEAR) return;
                buf.writeVec3(packet.from);
                buf.writeVec3(packet.to);
                buf.writeFloat((float) packet.heading.x);
                buf.writeFloat((float) packet.heading.y);
                buf.writeFloat((float) packet.heading.z);
                buf.writeFloat(packet.travel);
                buf.writeByte(packet.face == null ? 0 : packet.face.get3DDataValue() + 1);
            }, buf -> {
                var dimension = buf.readResourceLocation();
                int owner = buf.readVarInt(), id = buf.readVarInt();
                Cue cue = buf.readEnum(Cue.class);
                if (cue == Cue.CLEAR) return new GiantArrowPacket(dimension, owner, id, cue,
                        Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0, null);
                Vec3 from = buf.readVec3(), to = buf.readVec3();
                Vec3 direction = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                float travel = buf.readFloat();
                int face = buf.readUnsignedByte();
                if (face > 6) throw new DecoderException("Invalid Giant Arrow surface");
                return new GiantArrowPacket(dimension, owner, id, cue, from, to, direction, travel,
                        face == 0 ? null : Direction.from3DDataValue(face - 1));
            });

    static void send(ServerLevel level, ShenronBossEntity boss, int id, Cue cue, Vec3 from, Vec3 to,
                     Vec3 heading, float travel, Direction face) {
        var packet = new GiantArrowPacket(level.dimension().location(), boss.getId(), id, cue,
                from, to, heading, travel, face);
        if (cue == Cue.CLEAR) {
            PacketDistributor.sendToPlayersInDimension(level, packet);
        } else {
            Vec3 center = from.lerp(to, .5);
            PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z,
                    VIEW + 20 + center.distanceTo(to), packet);
        }
    }

    @Override public Type<GiantArrowPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("giant_arrow_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final GiantArrowPacket packet;
        private Received(GiantArrowPacket packet) { this.packet = packet; }
    }
}
