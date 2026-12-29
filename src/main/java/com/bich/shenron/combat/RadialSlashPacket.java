package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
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

/** One cast origin and angular basis, with collision-checked distances for each ribbon. */
public record RadialSlashPacket(ResourceLocation dimension, int owner, int cast, boolean clear,
                                Vec3 origin, double offset, List<Ray> rays) implements CustomPacketPayload {
    public static final int COUNT = 64, VIEW = 80;
    public static final double SPEED = 2.5, RANGE = 18;
    static final int CONTACT_LIMIT = 3;

    public record Ray(int slot, float from, float to, boolean finished, List<Contact> contacts) {}
    public record Contact(float along, Direction face) {}

    private static final Type<RadialSlashPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "radial_slash"));
    private static final StreamCodec<RegistryFriendlyByteBuf, RadialSlashPacket> CODEC =
            StreamCodec.of(RadialSlashPacket::write, RadialSlashPacket::read);

    public static Vec3 heading(double offset, int slot) {
        double angle = offset + slot * (Math.TAU / COUNT);
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    private static void write(RegistryFriendlyByteBuf buf, RadialSlashPacket packet) {
        buf.writeResourceLocation(packet.dimension);
        buf.writeVarInt(packet.owner);
        buf.writeBoolean(packet.clear);
        if (packet.clear) return;
        buf.writeVarInt(packet.cast);
        buf.writeVec3(packet.origin);
        buf.writeDouble(packet.offset);
        buf.writeByte(packet.rays.size());
        for (Ray ray : packet.rays) {
            buf.writeByte(ray.slot);
            buf.writeFloat(ray.from);
            buf.writeFloat(ray.to);
            buf.writeBoolean(ray.finished);
            buf.writeByte(ray.contacts.size());
            for (Contact contact : ray.contacts) {
                buf.writeFloat(contact.along);
                buf.writeByte(contact.face == null ? 0 : contact.face.get3DDataValue() + 1);
            }
        }
    }

    private static RadialSlashPacket read(RegistryFriendlyByteBuf buf) {
        var dimension = buf.readResourceLocation();
        int owner = buf.readVarInt();
        if (buf.readBoolean()) return new RadialSlashPacket(dimension, owner, 0, true, Vec3.ZERO, 0, List.of());
        int cast = buf.readVarInt();
        Vec3 origin = buf.readVec3();
        double offset = buf.readDouble();
        int count = buf.readUnsignedByte();
        if (count > COUNT) throw new DecoderException("Oversized Radial Slash frame");
        List<Ray> rays = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int slot = buf.readUnsignedByte();
            float from = buf.readFloat(), to = buf.readFloat();
            boolean end = buf.readBoolean();
            int size = buf.readUnsignedByte();
            if (slot >= COUNT || size > CONTACT_LIMIT) throw new DecoderException("Invalid Radial Slash ray");
            List<Contact> contacts = new ArrayList<>(size);
            for (int j = 0; j < size; j++) {
                float along = buf.readFloat();
                int face = buf.readUnsignedByte();
                if (face > 6) throw new DecoderException("Invalid Radial Slash contact face");
                contacts.add(new Contact(along, face == 0 ? null : Direction.from3DDataValue(face - 1)));
            }
            rays.add(new Ray(slot, from, to, end, List.copyOf(contacts)));
        }
        return new RadialSlashPacket(dimension, owner, cast, false, origin, offset, List.copyOf(rays));
    }

    static void send(ServerLevel level, ShenronBossEntity boss, int cast, Vec3 origin, double offset, List<Ray> rays) {
        var packet = new RadialSlashPacket(level.dimension().location(), boss.getId(), cast, false, origin, offset, List.copyOf(rays));
        PacketDistributor.sendToPlayersNear(level, null, origin.x, origin.y, origin.z, VIEW + RANGE + 8, packet);
    }

    static void clear(ServerLevel level, ShenronBossEntity boss) {
        PacketDistributor.sendToPlayersInDimension(level, new RadialSlashPacket(level.dimension().location(),
                boss.getId(), 0, true, Vec3.ZERO, 0, List.of()));
    }

    @Override public Type<RadialSlashPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("radial_slash_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final RadialSlashPacket packet;
        private Received(RadialSlashPacket packet) { this.packet = packet; }
    }
}
