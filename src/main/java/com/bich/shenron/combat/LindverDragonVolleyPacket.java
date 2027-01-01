package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

/** A single visual snapshot for all live shots of a cast, based on checked server segments. */
public record LindverDragonVolleyPacket(ResourceLocation dimension, int owner, UUID ownerUuid, int cast, long tick, Cue cue,
                                       int charge, Vec3 center, Vec3 aim, List<Shot> shots,
                                       List<Zone> zones) implements CustomPacketPayload {
    public enum Cue { CHARGE, RELEASE, FRAME, CLEAR, ZONES }
    public enum State { FLIGHT, IMPACT, FINAL_IMPACT }
    public record Shot(int slot, int age, State state, Vec3 from, Vec3 to, Vec3 aim, Direction face, double distance) {
        public boolean impact() { return state != State.FLIGHT; }
        public double distanceAt(double fraction) {
            return distance + from.distanceTo(to) * Math.clamp(fraction, 0, 1);
        }
    }
    public record Zone(Vec3 center, int age) {}

    public static final int VIEW_DISTANCE = 76;
    private static final Type<LindverDragonVolleyPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_dragon_volley"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverDragonVolleyPacket> CODEC =
            StreamCodec.of(LindverDragonVolleyPacket::write, LindverDragonVolleyPacket::read);

    private static void write(RegistryFriendlyByteBuf buf, LindverDragonVolleyPacket packet) {
        buf.writeResourceLocation(packet.dimension);
        buf.writeVarInt(packet.owner);
        buf.writeUUID(packet.ownerUuid);
        buf.writeVarInt(packet.cast);
        buf.writeVarLong(packet.tick);
        buf.writeEnum(packet.cue);
        switch (packet.cue) {
            case CHARGE -> buf.writeByte(packet.charge);
            case RELEASE -> { buf.writeVec3(packet.center); writeAim(buf, packet.aim); }
            case FRAME -> {
                buf.writeByte(packet.shots.size());
                for (Shot shot : packet.shots) {
                    buf.writeByte(shot.slot);
                    buf.writeByte(shot.age);
                    buf.writeByte(shot.state.ordinal());
                    buf.writeVec3(shot.from);
                    buf.writeVec3(shot.to);
                    writeAim(buf, shot.aim);
                    buf.writeByte(shot.face == null ? 0 : shot.face.get3DDataValue() + 1);
                    buf.writeDouble(shot.distance);
                }
            }
            case ZONES -> {
                buf.writeVarInt(packet.zones.size());
                for (Zone zone : packet.zones) {
                    buf.writeVec3(zone.center);
                    buf.writeByte(zone.age);
                }
            }
            case CLEAR -> { }
        }
    }

    private static LindverDragonVolleyPacket read(RegistryFriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        int owner = buf.readVarInt();
        UUID ownerUuid = buf.readUUID();
        int cast = buf.readVarInt();
        long tick = buf.readVarLong();
        Cue cue = buf.readEnum(Cue.class);
        int charge = 0;
        Vec3 center = Vec3.ZERO, aim = Vec3.ZERO;
        List<Shot> shots = List.of();
        List<Zone> zones = List.of();
        switch (cue) {
            case CHARGE -> charge = buf.readUnsignedByte();
            case RELEASE -> { center = buf.readVec3(); aim = readAim(buf); }
            case FRAME -> {
                int count = buf.readUnsignedByte();
                if (count > LindverDragonVolleySystem.VOLLEY_COUNT) throw new DecoderException("Oversized Dragon Volley frame");
                var frame = new ArrayList<Shot>(count);
                for (int i = 0; i < count; i++) {
                    int slot = buf.readUnsignedByte(), age = buf.readUnsignedByte(), state = buf.readUnsignedByte();
                    if (slot >= LindverDragonVolleySystem.VOLLEY_COUNT || state > State.FINAL_IMPACT.ordinal())
                        throw new DecoderException("Invalid Dragon Volley shot");
                    Vec3 from = buf.readVec3(), to = buf.readVec3(), heading = readAim(buf);
                    int face = buf.readUnsignedByte();
                    double distance = buf.readDouble();
                    if (face > 6 || distance < 0 || !Double.isFinite(distance))
                        throw new DecoderException("Invalid Dragon Volley contact or travel distance");
                    frame.add(new Shot(slot, age, State.values()[state], from, to, heading,
                            face == 0 ? null : Direction.from3DDataValue(face - 1), distance));
                }
                shots = List.copyOf(frame);
            }
            case ZONES -> {
                int count = buf.readVarInt();
                if (count < 0 || count > 2048) throw new DecoderException("Oversized Dragon Breath zone frame");
                var frame = new ArrayList<Zone>(count);
                for (int i = 0; i < count; i++) {
                    var point = buf.readVec3();
                    int age = buf.readUnsignedByte();
                    if (age > LindverDragonVolleySystem.BREATH_ZONE_TICKS)
                        throw new DecoderException("Invalid Dragon Breath zone age");
                    frame.add(new Zone(point, age));
                }
                zones = List.copyOf(frame);
            }
            case CLEAR -> { }
        }
        return new LindverDragonVolleyPacket(dimension, owner, ownerUuid, cast, tick, cue, charge, center, aim, shots, zones);
    }

    private static void writeAim(RegistryFriendlyByteBuf buf, Vec3 aim) {
        buf.writeFloat((float) aim.x);
        buf.writeFloat((float) aim.y);
        buf.writeFloat((float) aim.z);
    }

    private static Vec3 readAim(RegistryFriendlyByteBuf buf) {
        return new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    static void send(ServerLevel level, LindverEntity boss, int cast, Cue cue, int charge,
                     Vec3 center, Vec3 aim, List<Shot> shots) {
        var packet = new LindverDragonVolleyPacket(level.dimension().location(), boss.getId(), boss.getUUID(), cast, level.getGameTime(), cue, charge,
                center, aim, shots, List.of());
        double radius = switch (cue) {
            case FRAME -> VIEW_DISTANCE + 40;
            case CLEAR -> 256; // Projectiles may have outlived tracking of their caster.
            default -> VIEW_DISTANCE + 8;
        };
        PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, radius, packet);
    }

    static void sendZones(ServerLevel level, LindverEntity boss, List<Zone> zones) {
        for (var player : level.players()) {
            if (player.distanceToSqr(boss) > 256 * 256
                    && zones.stream().noneMatch(zone -> zone.center.distanceToSqr(player.position()) <= VIEW_DISTANCE * VIEW_DISTANCE))
                continue;
            double range = VIEW_DISTANCE * VIEW_DISTANCE;
            var nearby = zones.stream().filter(zone -> zone.center.distanceToSqr(player.position()) <= range).toList();
            PacketDistributor.sendToPlayer(player, new LindverDragonVolleyPacket(level.dimension().location(),
                    boss.getId(), boss.getUUID(), 0, level.getGameTime(), Cue.ZONES, 0, Vec3.ZERO, Vec3.ZERO, List.of(), nearby));
        }
    }

    @Override public Type<LindverDragonVolleyPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_dragon_volley_3").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final LindverDragonVolleyPacket packet;
        private Received(LindverDragonVolleyPacket packet) { this.packet = packet; }
    }
}
