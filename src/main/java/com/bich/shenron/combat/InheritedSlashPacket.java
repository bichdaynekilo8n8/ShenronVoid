package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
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

/** Flight is drawn only between server-checked positions. Contacts use that segment's time. */
public record InheritedSlashPacket(ResourceLocation dimension, int owner, int shot, int age,
                                   Vec3 from, Vec3 to, Vec3 direction, float roll,
                                   boolean terminal, List<Impact> impacts) implements CustomPacketPayload {
    public record Impact(float fraction, Vec3 point, Vec3 normal, boolean block) {}

    public static final int AFTERGLOW = 0; // Flight IDs start at one.
    static final int MAX_IMPACTS = 128;
    private static final double RANGE = 88;
    public static final Type<InheritedSlashPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "inherited_slash"));
    private static final StreamCodec<RegistryFriendlyByteBuf, InheritedSlashPacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension);
                buf.writeVarInt(p.owner);
                buf.writeVarInt(p.shot);
                buf.writeByte(p.age);
                buf.writeVec3(p.from);
                buf.writeVec3(p.to);
                buf.writeVec3(p.direction);
                buf.writeFloat(p.roll);
                buf.writeBoolean(p.terminal);
                buf.writeByte(p.impacts.size());
                for (Impact hit : p.impacts) {
                    buf.writeFloat(hit.fraction);
                    buf.writeVec3(hit.point);
                    buf.writeVec3(hit.normal);
                    buf.writeBoolean(hit.block);
                }
            },
            buf -> {
                var dimension = buf.readResourceLocation();
                int owner = buf.readVarInt(), shot = buf.readVarInt(), age = buf.readUnsignedByte();
                Vec3 from = buf.readVec3(), to = buf.readVec3(), direction = buf.readVec3();
                float roll = buf.readFloat();
                boolean terminal = buf.readBoolean();
                int count = buf.readUnsignedByte();
                if (count > MAX_IMPACTS) throw new io.netty.handler.codec.DecoderException("Too many slash contacts");
                List<Impact> impacts = new ArrayList<>(count);
                for (int i = 0; i < count; i++)
                    impacts.add(new Impact(buf.readFloat(), buf.readVec3(), buf.readVec3(), buf.readBoolean()));
                return new InheritedSlashPacket(dimension, owner, shot, age, from, to, direction, roll,
                        terminal, List.copyOf(impacts));
            });

    void send(ServerLevel level) {
        PacketDistributor.sendToPlayersNear(level, null, to.x, to.y, to.z, RANGE, this);
    }

    @Override public Type<InheritedSlashPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("inherited_slash_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final InheritedSlashPacket packet;

        private Received(InheritedSlashPacket packet) {
            this.packet = packet;
        }
    }
}
