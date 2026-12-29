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

/** Batches tested flight segments and contacts; this payload carries no gameplay authority. */
public record AirSlashBarragePacket(ResourceLocation dimension, int owner, boolean clear, List<Blade> blades)
        implements CustomPacketPayload {
    public record Contact(Vec3 at, Direction face) {}
    public record Blade(int id, int slot, Vec3 from, Vec3 to, Vec3 heading, float travel,
                        boolean terminal, List<Contact> contacts) {}

    static final int CONTACT_LIMIT = 6;
    private static final int FRAME_LIMIT = 32;
    public static final int VIEW = 76;
    private static final Type<AirSlashBarragePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "air_slash_barrage"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AirSlashBarragePacket> CODEC =
            StreamCodec.of(AirSlashBarragePacket::write, AirSlashBarragePacket::read);

    private static void write(RegistryFriendlyByteBuf buf, AirSlashBarragePacket packet) {
        buf.writeResourceLocation(packet.dimension);
        buf.writeVarInt(packet.owner);
        buf.writeBoolean(packet.clear);
        buf.writeByte(packet.blades.size());
        for (Blade blade : packet.blades) {
            buf.writeVarInt(blade.id);
            buf.writeByte(blade.slot);
            buf.writeVec3(blade.from);
            buf.writeVec3(blade.to);
            buf.writeFloat((float) blade.heading.x);
            buf.writeFloat((float) blade.heading.y);
            buf.writeFloat((float) blade.heading.z);
            buf.writeFloat(blade.travel);
            buf.writeBoolean(blade.terminal);
            buf.writeByte(blade.contacts.size());
            for (Contact contact : blade.contacts) {
                buf.writeVec3(contact.at);
                buf.writeByte(contact.face == null ? 0 : contact.face.get3DDataValue() + 1);
            }
        }
    }

    private static AirSlashBarragePacket read(RegistryFriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        int owner = buf.readVarInt();
        boolean clear = buf.readBoolean();
        int count = buf.readUnsignedByte();
        if (count > FRAME_LIMIT) throw new DecoderException("Oversized air slash frame");
        List<Blade> blades = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = buf.readVarInt(), slot = buf.readUnsignedByte();
            if (slot >= AirSlashBarrageProfile.COUNT) throw new DecoderException("Invalid air slash slot");
            Vec3 from = buf.readVec3(), to = buf.readVec3();
            Vec3 heading = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
            float travel = buf.readFloat();
            boolean terminal = buf.readBoolean();
            int contacts = buf.readUnsignedByte();
            if (contacts > CONTACT_LIMIT) throw new DecoderException("Oversized air slash contacts");
            List<Contact> hits = new ArrayList<>(contacts);
            for (int j = 0; j < contacts; j++) {
                Vec3 at = buf.readVec3();
                int face = buf.readUnsignedByte();
                if (face > 6) throw new DecoderException("Invalid air slash contact face");
                hits.add(new Contact(at, face == 0 ? null : Direction.from3DDataValue(face - 1)));
            }
            blades.add(new Blade(id, slot, from, to, heading, travel, terminal, List.copyOf(hits)));
        }
        return new AirSlashBarragePacket(dimension, owner, clear, List.copyOf(blades));
    }

    static void send(ServerLevel level, ShenronBossEntity boss, List<Blade> blades) {
        for (int from = 0; from < blades.size(); from += FRAME_LIMIT) {
            List<Blade> batch = List.copyOf(blades.subList(from, Math.min(blades.size(), from + FRAME_LIMIT)));
            Vec3 center = batch.getFirst().from;
            double radius = VIEW + 8;
            for (Blade blade : batch) radius = Math.max(radius, VIEW + 8 + center.distanceTo(blade.to));
            var packet = new AirSlashBarragePacket(level.dimension().location(), boss.getId(), false, batch);
            PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, radius, packet);
        }
    }

    static void clear(ServerLevel level, ShenronBossEntity boss) {
        PacketDistributor.sendToPlayersInDimension(level,
                new AirSlashBarragePacket(level.dimension().location(), boss.getId(), true, List.of()));
    }

    @Override public Type<AirSlashBarragePacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("air_slash_barrage_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final AirSlashBarragePacket packet;
        private Received(AirSlashBarragePacket packet) { this.packet = packet; }
    }
}
