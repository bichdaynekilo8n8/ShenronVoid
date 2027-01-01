package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Visual snapshots of the server's collision-tested projectiles, plus their one-shot cues. */
public record LindverAerialAssaultPacket(ResourceLocation dimension, UUID cast, int actor, UUID owner, long tick, List<Frame> frames)
        implements CustomPacketPayload {
    public enum Stage { LAUNCH, FLIGHT, IMPACT, CANCEL, DASH_HIT, LAND }

    public record Frame(int id, Stage stage, Vec3 from, Vec3 to, Vec3 heading, float travel, Direction face) {}

    public static final int VIEW = 72;
    private static final int MAX_FRAMES = 16;
    private static final Type<LindverAerialAssaultPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_aerial_assault_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverAerialAssaultPacket> CODEC =
            StreamCodec.of(LindverAerialAssaultPacket::write, LindverAerialAssaultPacket::read);

    private static void write(RegistryFriendlyByteBuf buffer, LindverAerialAssaultPacket packet) {
        buffer.writeResourceLocation(packet.dimension);
        buffer.writeUUID(packet.cast);
        buffer.writeVarInt(packet.actor);
        buffer.writeUUID(packet.owner);
        buffer.writeVarLong(packet.tick);
        buffer.writeByte(packet.frames.size());
        for (Frame frame : packet.frames) {
            buffer.writeVarInt(frame.id);
            buffer.writeEnum(frame.stage);
            buffer.writeVec3(frame.from);
            buffer.writeVec3(frame.to);
            buffer.writeFloat((float) frame.heading.x);
            buffer.writeFloat((float) frame.heading.y);
            buffer.writeFloat((float) frame.heading.z);
            buffer.writeFloat(frame.travel);
            buffer.writeByte(frame.face == null ? 0 : frame.face.get3DDataValue() + 1);
        }
    }

    private static LindverAerialAssaultPacket read(RegistryFriendlyByteBuf buffer) {
        var dimension = buffer.readResourceLocation();
        var cast = buffer.readUUID();
        int actor = buffer.readVarInt();
        UUID owner = buffer.readUUID();
        long tick = buffer.readVarLong();
        int count = buffer.readUnsignedByte();
        if (count > MAX_FRAMES) throw new DecoderException("Oversized Aerial Assault frame batch");
        List<Frame> frames = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = buffer.readVarInt();
            var stage = buffer.readEnum(Stage.class);
            Vec3 from = buffer.readVec3(), to = buffer.readVec3();
            Vec3 heading = new Vec3(buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
            float travel = buffer.readFloat();
            int face = buffer.readUnsignedByte();
            if (face > 6) throw new DecoderException("Invalid Aerial Assault block face");
            frames.add(new Frame(id, stage, from, to, heading, travel, face == 0 ? null : Direction.from3DDataValue(face - 1)));
        }
        return new LindverAerialAssaultPacket(dimension, cast, actor, owner, tick, List.copyOf(frames));
    }

    static void publish(ServerLevel level, LindverEntity caster, UUID cast, ArrayList<Frame> frames) {
        if (frames.isEmpty()) return;
        for (int i = 0; i < frames.size(); i += MAX_FRAMES) {
            List<Frame> batch = List.copyOf(frames.subList(i, Math.min(i + MAX_FRAMES, frames.size())));
            Vec3 center = batch.getFirst().to;
            double radius = VIEW;
            for (Frame frame : batch) radius = Math.max(radius, VIEW + center.distanceTo(frame.to));
            var packet = new LindverAerialAssaultPacket(level.dimension().location(), cast, caster.getId(), caster.getUUID(),
                    level.getGameTime(), batch);
            PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, radius, packet);
        }
        frames.clear();
    }

    @Override public Type<LindverAerialAssaultPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_aerial_assault_visual_2").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final LindverAerialAssaultPacket packet;
        private Received(LindverAerialAssaultPacket packet) { this.packet = packet; }
    }
}
