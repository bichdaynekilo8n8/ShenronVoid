package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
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

import java.util.UUID;

/** Work snapshots and the single server resolution of an Injury Punch. */
public record InjuryPunchPacket(ResourceLocation dimension, int owner, UUID cast, Cue cue,
                                int elapsed, Vec3 fist, Vec3 forward, Vec3 contact) implements CustomPacketPayload {
    public enum Cue { CHARGE, MISS, HIT, CANCEL }

    public static final double VIEW = 64;
    static final int IDLE_SYNC = 8;
    private static final Type<InjuryPunchPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "injury_punch"));
    private static final StreamCodec<RegistryFriendlyByteBuf, InjuryPunchPacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension);
                buf.writeVarInt(p.owner);
                buf.writeUUID(p.cast);
                buf.writeEnum(p.cue);
                if (p.cue == Cue.CANCEL) return;
                buf.writeByte(p.elapsed);
                buf.writeVec3(p.fist);
                buf.writeFloat((float) p.forward.x);
                buf.writeFloat((float) p.forward.y);
                buf.writeFloat((float) p.forward.z);
                if (p.cue == Cue.HIT) buf.writeVec3(p.contact);
            },
            buf -> {
                var dimension = buf.readResourceLocation();
                int owner = buf.readVarInt();
                UUID cast = buf.readUUID();
                Cue cue = buf.readEnum(Cue.class);
                if (cue == Cue.CANCEL) return new InjuryPunchPacket(dimension, owner, cast, cue, 0,
                        Vec3.ZERO, Vec3.ZERO, Vec3.ZERO);
                int elapsed = buf.readUnsignedByte();
                Vec3 fist = buf.readVec3();
                Vec3 forward = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                return new InjuryPunchPacket(dimension, owner, cast, cue, elapsed, fist, forward,
                        cue == Cue.HIT ? buf.readVec3() : Vec3.ZERO);
            });

    static void send(ServerLevel level, ShenronBossEntity boss, UUID cast, Cue cue, int elapsed,
                     Vec3 fist, Vec3 forward, Vec3 contact) {
        var packet = new InjuryPunchPacket(level.dimension().location(), boss.getId(), cast, cue,
                elapsed, fist, forward, contact);
        PacketDistributor.sendToPlayersNear(level, null, fist.x, fist.y, fist.z, VIEW + 8, packet);
    }

    @Override public Type<InjuryPunchPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("injury_punch_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final InjuryPunchPacket packet;

        private Received(InjuryPunchPacket packet) {
            this.packet = packet;
        }
    }
}
