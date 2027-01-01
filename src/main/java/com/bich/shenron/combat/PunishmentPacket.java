package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;

public record PunishmentPacket(ResourceLocation dimension, int caster, long cast, Vec3 anchor,
                               int charge, int rain, int radius, boolean cancelled, List<Wave> waves)
        implements CustomPacketPayload {
    public record Beam(Vec3 foot, long seed) {
        public AABB bounds(Vec3 anchor) {
            return new AABB(foot.x - 2, foot.y, foot.z - 2, foot.x + 2, anchor.y + 64, foot.z + 2);
        }
    }
    public record Wave(int id, long impact, List<Beam> beams) {}

    private static final Type<PunishmentPacket> ID = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "heavenly_punishment"));
    static final StreamCodec<RegistryFriendlyByteBuf, PunishmentPacket> CODEC =
            StreamCodec.of(PunishmentPacket::write, PunishmentPacket::read);

    private static void write(RegistryFriendlyByteBuf buf, PunishmentPacket packet) {
        buf.writeResourceLocation(packet.dimension);
        buf.writeVarInt(packet.caster);
        buf.writeVarLong(packet.cast);
        buf.writeVec3(packet.anchor);
        buf.writeVarInt(packet.charge);
        buf.writeVarInt(packet.rain);
        buf.writeVarInt(packet.radius);
        buf.writeBoolean(packet.cancelled);
        buf.writeVarInt(packet.waves.size());
        for (var wave : packet.waves) {
            buf.writeVarInt(wave.id);
            buf.writeVarLong(wave.impact);
            buf.writeVarInt(wave.beams.size());
            for (var beam : wave.beams) {
                buf.writeVec3(beam.foot);
                buf.writeLong(beam.seed);
            }
        }
    }

    private static PunishmentPacket read(RegistryFriendlyByteBuf buf) {
        var dimension = buf.readResourceLocation();
        int caster = buf.readVarInt();
        long cast = buf.readVarLong();
        var anchor = buf.readVec3();
        int charge = bounded(buf, 400, 2400), rain = bounded(buf, 20, 2400), radius = bounded(buf, 16, 96);
        boolean cancelled = buf.readBoolean();
        int count = bounded(buf, 0, 12);
        var waves = new ArrayList<Wave>(count);
        for (int i = 0; i < count; i++) {
            int id = bounded(buf, 0, (rain - 1) / 4);
            long impact = buf.readVarLong();
            if (impact != cast + charge + id * 4L) throw new IllegalArgumentException("Invalid judgment deadline");
            int size = bounded(buf, 0, 80);
            var beams = new ArrayList<Beam>(size);
            for (int j = 0; j < size; j++) {
                Vec3 foot = buf.readVec3();
                if (!Double.isFinite(foot.lengthSqr()) || Math.abs(foot.x - anchor.x) > radius
                        || Math.abs(foot.z - anchor.z) > radius || foot.y >= anchor.y + 64)
                    throw new IllegalArgumentException("Invalid judgment position");
                beams.add(new Beam(foot, buf.readLong()));
            }
            waves.add(new Wave(id, impact, List.copyOf(beams)));
        }
        if (!Double.isFinite(anchor.lengthSqr())) throw new IllegalArgumentException("Invalid judgment anchor");
        return new PunishmentPacket(dimension, caster, cast, anchor, charge, rain, radius, cancelled, List.copyOf(waves));
    }

    private static int bounded(RegistryFriendlyByteBuf buf, int min, int max) {
        int value = buf.readVarInt();
        if (value < min || value > max) throw new IllegalArgumentException("Invalid judgment field");
        return value;
    }

    @Override public Type<PunishmentPacket> type() { return ID; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("punishment_1").playToClient(ID, CODEC, (packet, context) -> context.enqueueWork(() -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        }));
    }

    public static final class Received extends Event {
        public final PunishmentPacket packet;
        private Received(PunishmentPacket packet) { this.packet = packet; }
    }
}
